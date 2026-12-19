package io.github.cleanyourtv.sourcedecks.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.PKCS8EncodedKeySpec;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Pure-Java self-signed X.509 v3 RSA-2048 certificate generator & persistent store
 * for Android TV Remote v2 mutual TLS pairing (zero BouncyCastle dependency).
 */
final class MinimalCert {
    private static final String PREFS = "sd_atv_cert";
    private static final String KEY_PRIV = "priv_b64";
    private static final String KEY_CERT = "cert_b64";

    final PrivateKey privateKey;
    final X509Certificate certificate;

    private MinimalCert(PrivateKey privateKey, X509Certificate certificate) {
        this.privateKey = privateKey;
        this.certificate = certificate;
    }

    static synchronized MinimalCert loadOrCreate(Context context) throws Exception {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String privB64 = prefs.getString(KEY_PRIV, "");
        String certB64 = prefs.getString(KEY_CERT, "");
        if (!privB64.isEmpty() && !certB64.isEmpty()) {
            try {
                byte[] privBytes = Base64.decode(privB64, Base64.DEFAULT);
                byte[] certBytes = Base64.decode(certB64, Base64.DEFAULT);
                PrivateKey pk = KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(privBytes));
                X509Certificate cert = (X509Certificate) CertificateFactory.getInstance("X.509")
                        .generateCertificate(new ByteArrayInputStream(certBytes));
                return new MinimalCert(pk, cert);
            } catch (Throwable ignored) {
                // Regenerate cleanly if corrupted
            }
        }

        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(2048);
        KeyPair kp = kpg.generateKeyPair();
        byte[] certDer = buildSelfSignedX509(kp);
        X509Certificate cert = (X509Certificate) CertificateFactory.getInstance("X.509")
                .generateCertificate(new ByteArrayInputStream(certDer));

        prefs.edit()
                .putString(KEY_PRIV, Base64.encodeToString(kp.getPrivate().getEncoded(), Base64.NO_WRAP))
                .putString(KEY_CERT, Base64.encodeToString(certDer, Base64.NO_WRAP))
                .apply();
        return new MinimalCert(kp.getPrivate(), cert);
    }

    private static byte[] buildSelfSignedX509(KeyPair kp) throws Exception {
        // OID sha256WithRSAEncryption: 1.2.840.113549.1.1.11
        byte[] sigAlg = seq(concat(
                oid(new byte[]{0x2A, (byte) 0x86, 0x48, (byte) 0x86, (byte) 0xF7, 0x0D, 0x01, 0x01, 0x0B}),
                new byte[]{0x05, 0x00}
        ));
        // Subject/Issuer: CN=Source Deck Remote
        byte[] name = seq(set(seq(concat(
                oid(new byte[]{0x55, 0x04, 0x03}),
                utf8("Source Deck Remote")
        ))));

        long now = System.currentTimeMillis();
        Date notBefore = new Date(now - 86_400_000L);
        Date notAfter = new Date(now + 10L * 365 * 86_400_000L);
        byte[] validity = seq(concat(utcTime(notBefore), utcTime(notAfter)));

        byte[] version = ctxExplicit(0, integer(BigInteger.valueOf(2))); // v3
        byte[] serial = integer(BigInteger.valueOf(now));
        byte[] spki = kp.getPublic().getEncoded();

        byte[] tbs = seq(concat(version, serial, sigAlg, name, validity, name, spki));

        Signature sig = Signature.getInstance("SHA256withRSA");
        sig.initSign(kp.getPrivate());
        sig.update(tbs);
        byte[] sigBytes = sig.sign();

        return seq(concat(tbs, sigAlg, bitString(sigBytes)));
    }

    private static byte[] oid(byte[] val) { return tlv(0x06, val); }
    private static byte[] utf8(String s) { return tlv(0x0C, s.getBytes(StandardCharsets.UTF_8)); }
    private static byte[] integer(BigInteger bi) { return tlv(0x02, bi.toByteArray()); }
    private static byte[] seq(byte[] content) { return tlv(0x30, content); }
    private static byte[] set(byte[] content) { return tlv(0x31, content); }
    private static byte[] ctxExplicit(int tag, byte[] content) { return tlv(0xA0 | tag, content); }

    private static byte[] bitString(byte[] bytes) {
        byte[] val = new byte[bytes.length + 1];
        val[0] = 0;
        System.arraycopy(bytes, 0, val, 1, bytes.length);
        return tlv(0x03, val);
    }

    private static byte[] utcTime(Date d) {
        SimpleDateFormat fmt = new SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US);
        fmt.setTimeZone(TimeZone.getTimeZone("UTC"));
        return tlv(0x17, fmt.format(d).getBytes(StandardCharsets.US_ASCII));
    }

    private static byte[] tlv(int tag, byte[] content) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(tag);
        int len = content.length;
        if (len < 128) {
            out.write(len);
        } else if (len < 256) {
            out.write(0x81);
            out.write(len);
        } else if (len < 65536) {
            out.write(0x82);
            out.write((len >> 8) & 0xFF);
            out.write(len & 0xFF);
        } else {
            out.write(0x83);
            out.write((len >> 16) & 0xFF);
            out.write((len >> 8) & 0xFF);
            out.write(len & 0xFF);
        }
        out.write(content, 0, len);
        return out.toByteArray();
    }

    private static byte[] concat(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] p : parts) out.write(p, 0, p.length);
        return out.toByteArray();
    }
}
