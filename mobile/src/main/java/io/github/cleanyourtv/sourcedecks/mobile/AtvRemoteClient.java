package io.github.cleanyourtv.sourcedecks.mobile;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.security.MessageDigest;
import java.security.Principal;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.security.interfaces.RSAPublicKey;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.net.ssl.KeyManager;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509KeyManager;
import javax.net.ssl.X509TrustManager;

/**
 * Pure-Java client for the official Android TV Remote v2 protocol:
 *   - Pairing: mutual-TLS Polo protobuf over port 6467
 *   - Control: mutual-TLS RemoteMessage protobuf over port 6466
 * Works system-wide in every app on Android TV / Mi TV without ADB.
 */
final class AtvRemoteClient {
    static final int PAIRING_PORT = 6467;
    static final int REMOTE_PORT = 6466;
    private static final String PREFS = "sd_atv_cert";
    private static final String KEY_PAIRED_HOST = "paired_host";

    private static final int PROTO_VERSION = 2;
    private static final int STATUS_OK = 200;
    private static final int KEY_DIR_SHORT = 3;

    private final Context appContext;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private volatile SSLSocket pairSocket;
    private volatile OutputStream pairOut;
    private volatile InputStream pairIn;
    private volatile X509Certificate pairServerCert;
    private volatile MinimalCert clientCert;

    private volatile SSLSocket remoteSocket;
    private volatile OutputStream remoteOut;
    private volatile String connectedHost = "";
    private volatile boolean remoteReady = false;

    interface Callback {
        void onResult(boolean ok, String message);
    }

    AtvRemoteClient(Context context) {
        this.appContext = context.getApplicationContext();
    }

    boolean isPairedFor(String host) {
        if (host == null || host.isEmpty()) return false;
        String saved = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_PAIRED_HOST, "");
        return host.equals(saved);
    }

    boolean isConnectedTo(String host) {
        return remoteReady && host != null && host.equals(connectedHost) && remoteSocket != null && !remoteSocket.isClosed();
    }

    void startPairing(String host, Callback cb) {
        io.execute(() -> {
            closePairing();
            try {
                MinimalCert cert = MinimalCert.loadOrCreate(appContext);
                clientCert = cert;
                SSLContext ssl = createSslContext(cert);
                SSLSocket sock = (SSLSocket) ssl.getSocketFactory().createSocket();
                sock.connect(new InetSocketAddress(host, PAIRING_PORT), 5000);
                sock.setSoTimeout(30000);
                sock.startHandshake();

                Certificate[] peer = sock.getSession().getPeerCertificates();
                if (peer.length == 0 || !(peer[0] instanceof X509Certificate)) {
                    throw new IllegalStateException("No TV certificate");
                }
                pairServerCert = (X509Certificate) peer[0];
                pairSocket = sock;
                pairOut = sock.getOutputStream();
                pairIn = sock.getInputStream();

                // 1. PairingRequest
                byte[] reqMsg = new ProtoLite.Writer()
                        .varint(1, PROTO_VERSION)
                        .varint(2, STATUS_OK)
                        .message(10, new ProtoLite.Writer()
                                .string(1, "SourceDeckRemote")
                                .string(2, "Source Deck")
                                .toByteArray())
                        .toByteArray();
                sendFramed(pairOut, reqMsg);
                readPairingAck(pairIn);

                // 2. PairingOption (hexadecimal, 6 chars, input role)
                byte[] enc = new ProtoLite.Writer()
                        .varint(1, 3) // ENCODING_TYPE_HEXADECIMAL
                        .varint(2, 6) // symbol_length
                        .toByteArray();
                byte[] optMsg = new ProtoLite.Writer()
                        .varint(1, PROTO_VERSION)
                        .varint(2, STATUS_OK)
                        .message(20, new ProtoLite.Writer()
                                .message(1, enc) // input_encodings
                                .varint(3, 1)    // preferred_role = ROLE_TYPE_INPUT
                                .toByteArray())
                        .toByteArray();
                sendFramed(pairOut, optMsg);
                readPairingAck(pairIn);

                // 3. PairingConfiguration
                byte[] cfgMsg = new ProtoLite.Writer()
                        .varint(1, PROTO_VERSION)
                        .varint(2, STATUS_OK)
                        .message(30, new ProtoLite.Writer()
                                .message(1, enc) // encoding
                                .varint(2, 1)    // client_role = ROLE_TYPE_INPUT
                                .toByteArray())
                        .toByteArray();
                sendFramed(pairOut, cfgMsg);
                readPairingAck(pairIn);

                cb.onResult(true, "Enter the 6-character code shown on your TV.");
            } catch (Throwable t) {
                closePairing();
                cb.onResult(false, "Pairing start failed: " + t.getMessage());
            }
        });
    }

    void submitPairingCode(String host, String hexCode, Callback cb) {
        io.execute(() -> {
            try {
                if (pairOut == null || pairIn == null || pairServerCert == null || clientCert == null) {
                    cb.onResult(false, "Start pairing first.");
                    return;
                }
                String clean = hexCode.trim().toUpperCase().replaceAll("[^0-9A-F]", "");
                if (clean.length() != 6) {
                    cb.onResult(false, "Code must be 6 hex characters.");
                    return;
                }
                byte[] codeBytes = hexToBytes(clean);
                RSAPublicKey cKey = (RSAPublicKey) clientCert.certificate.getPublicKey();
                RSAPublicKey sKey = (RSAPublicKey) pairServerCert.getPublicKey();

                MessageDigest md = MessageDigest.getInstance("SHA-256");
                md.update(stripLeadingZero(cKey.getModulus()));
                md.update(stripLeadingZero(cKey.getPublicExponent()));
                md.update(stripLeadingZero(sKey.getModulus()));
                md.update(stripLeadingZero(sKey.getPublicExponent()));
                md.update(codeBytes, 1, 2);
                byte[] digest = md.digest();

                if ((digest[0] & 0xFF) != (codeBytes[0] & 0xFF)) {
                    cb.onResult(false, "Code does not match TV.");
                    return;
                }

                byte[] secretMsg = new ProtoLite.Writer()
                        .varint(1, PROTO_VERSION)
                        .varint(2, STATUS_OK)
                        .message(40, new ProtoLite.Writer()
                                .bytes(1, digest)
                                .toByteArray())
                        .toByteArray();
                sendFramed(pairOut, secretMsg);
                readPairingAck(pairIn);
                closePairing();

                appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                        .edit()
                        .putString(KEY_PAIRED_HOST, host)
                        .apply();
                cb.onResult(true, "Paired! Connecting to TV remote...");
                connectRemote(host, (ok, msg) -> {});
            } catch (Throwable t) {
                closePairing();
                cb.onResult(false, "Pairing failed: " + t.getMessage());
            }
        });
    }

    void connectRemote(String host, Callback cb) {
        if (host == null || host.isEmpty()) return;
        if (isConnectedTo(host)) {
            cb.onResult(true, "Connected");
            return;
        }
        io.execute(() -> {
            closeRemote();
            try {
                MinimalCert cert = MinimalCert.loadOrCreate(appContext);
                SSLContext ssl = createSslContext(cert);
                SSLSocket sock = (SSLSocket) ssl.getSocketFactory().createSocket();
                sock.connect(new InetSocketAddress(host, REMOTE_PORT), 4000);
                sock.startHandshake();
                remoteSocket = sock;
                remoteOut = sock.getOutputStream();
                connectedHost = host;
                remoteReady = false;

                // Start reader loop for Configure / SetActive / Ping
                new Thread(() -> readLoop(sock, cb), "atv-remote-rx").start();
            } catch (Throwable t) {
                closeRemote();
                cb.onResult(false, "Remote connect failed: " + t.getMessage());
            }
        });
    }

    void sendKey(String host, int androidKeyCode, Callback cb) {
        io.execute(() -> {
            try {
                if (!isConnectedTo(host)) {
                    cb.onResult(false, "TV Remote not connected");
                    return;
                }
                byte[] msg = new ProtoLite.Writer()
                        .message(10, new ProtoLite.Writer()
                                .varint(1, androidKeyCode)
                                .varint(2, KEY_DIR_SHORT)
                                .toByteArray())
                        .toByteArray();
                sendFramed(remoteOut, msg);
                cb.onResult(true, "");
            } catch (Throwable t) {
                closeRemote();
                cb.onResult(false, "Key failed: " + t.getMessage());
            }
        });
    }

    void shutdown() {
        closePairing();
        closeRemote();
        io.shutdownNow();
    }

    private void readLoop(SSLSocket sock, Callback connectCb) {
        boolean notified = false;
        try {
            InputStream in = sock.getInputStream();
            while (!sock.isClosed()) {
                byte[] frame = ProtoLite.readFrame(in);
                if (frame == null) break;
                ProtoLite.Reader r = new ProtoLite.Reader(frame);
                while (r.hasMore()) {
                    int tag = r.readTag();
                    int field = tag >>> 3;
                    int wire = tag & 7;
                    if (field == 1 && wire == 2) { // remote_configure
                        r.skip(wire);
                        byte[] devInfo = new ProtoLite.Writer()
                                .string(1, "SourceDeck")
                                .string(2, "Android")
                                .varint(3, 1)
                                .string(4, "1.9")
                                .string(5, "io.github.cleanyourtv.sourcedecks.mobile")
                                .string(6, "1.9")
                                .toByteArray();
                        byte[] cfg = new ProtoLite.Writer()
                                .message(1, new ProtoLite.Writer()
                                        .varint(1, 622)
                                        .message(2, devInfo)
                                        .toByteArray())
                                .toByteArray();
                        sendFramed(remoteOut, cfg);
                    } else if (field == 2 && wire == 2) { // remote_set_active
                        r.skip(wire);
                        byte[] active = new ProtoLite.Writer()
                                .message(2, new ProtoLite.Writer()
                                        .varint(1, 622)
                                        .toByteArray())
                                .toByteArray();
                        sendFramed(remoteOut, active);
                        remoteReady = true;
                        if (!notified) {
                            notified = true;
                            connectCb.onResult(true, "ATV Remote connected");
                        }
                    } else if (field == 8 && wire == 2) { // remote_ping_request
                        byte[] inner = r.readBytes();
                        long val1 = 0;
                        ProtoLite.Reader ir = new ProtoLite.Reader(inner);
                        while (ir.hasMore()) {
                            int it = ir.readTag();
                            if ((it >>> 3) == 1 && (it & 7) == 0) val1 = ir.readVarint();
                            else ir.skip(it & 7);
                        }
                        byte[] pong = new ProtoLite.Writer()
                                .message(9, new ProtoLite.Writer()
                                        .varint(1, val1)
                                        .toByteArray())
                                .toByteArray();
                        sendFramed(remoteOut, pong);
                    } else {
                        r.skip(wire);
                    }
                }
            }
        } catch (Throwable ignored) {
        } finally {
            closeRemote();
        }
    }

    private void readPairingAck(InputStream in) throws Exception {
        byte[] frame = ProtoLite.readFrame(in);
        if (frame == null) throw new IllegalStateException("TV closed pairing connection");
        ProtoLite.Reader r = new ProtoLite.Reader(frame);
        long status = STATUS_OK;
        while (r.hasMore()) {
            int tag = r.readTag();
            int field = tag >>> 3;
            int wire = tag & 7;
            if (field == 2 && wire == 0) status = r.readVarint();
            else r.skip(wire);
        }
        if (status != STATUS_OK) {
            throw new IllegalStateException("TV rejected pairing (status " + status + ")");
        }
    }

    private synchronized void sendFramed(OutputStream out, byte[] payload) throws Exception {
        if (out == null) throw new IllegalStateException("Not connected");
        out.write(ProtoLite.frame(payload));
        out.flush();
    }

    private void closePairing() {
        try { if (pairSocket != null) pairSocket.close(); } catch (Throwable ignored) {}
        pairSocket = null;
        pairOut = null;
        pairIn = null;
        pairServerCert = null;
    }

    private void closeRemote() {
        remoteReady = false;
        try { if (remoteSocket != null) remoteSocket.close(); } catch (Throwable ignored) {}
        remoteSocket = null;
        remoteOut = null;
        connectedHost = "";
    }

    private static SSLContext createSslContext(MinimalCert cert) throws Exception {
        KeyManager[] kms = new KeyManager[]{new X509KeyManager() {
            @Override public String[] getClientAliases(String keyType, Principal[] issuers) {
                return new String[]{"client"};
            }
            @Override public String chooseClientAlias(String[] keyType, Principal[] issuers, Socket socket) {
                return "client";
            }
            @Override public String[] getServerAliases(String keyType, Principal[] issuers) {
                return null;
            }
            @Override public String chooseServerAlias(String keyType, Principal[] issuers, Socket socket) {
                return null;
            }
            @Override public X509Certificate[] getCertificateChain(String alias) {
                return new X509Certificate[]{cert.certificate};
            }
            @Override public PrivateKey getPrivateKey(String alias) {
                return cert.privateKey;
            }
        }};

        TrustManager[] trustAll = new TrustManager[]{new X509TrustManager() {
            @Override public void checkClientTrusted(X509Certificate[] c, String a) {}
            @Override public void checkServerTrusted(X509Certificate[] c, String a) {}
            @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
        }};

        SSLContext ssl = SSLContext.getInstance("TLS");
        ssl.init(kms, trustAll, new SecureRandom());
        return ssl;
    }

    private static byte[] stripLeadingZero(BigInteger bi) {
        byte[] b = bi.toByteArray();
        if (b.length > 1 && b[0] == 0) {
            byte[] trimmed = new byte[b.length - 1];
            System.arraycopy(b, 1, trimmed, 0, trimmed.length);
            return trimmed;
        }
        return b;
    }

    private static byte[] hexToBytes(String hex) {
        byte[] out = new byte[hex.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }
}
