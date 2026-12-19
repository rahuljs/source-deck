package io.github.cleanyourtv.sourcedecks.mobile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Tiny protobuf wire-format encoder/decoder for Android TV Remote v2 messages.
 * Avoids pulling in the multi-megabyte protobuf-java dependency.
 */
final class ProtoLite {
    private ProtoLite() {}

    static final class Writer {
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();

        Writer varint(int field, long value) {
            writeVarint((field << 3) | 0);
            writeVarint(value);
            return this;
        }

        Writer bool(int field, boolean value) {
            return varint(field, value ? 1 : 0);
        }

        Writer bytes(int field, byte[] data) {
            if (data == null) return this;
            writeVarint((field << 3) | 2);
            writeVarint(data.length);
            out.write(data, 0, data.length);
            return this;
        }

        Writer string(int field, String s) {
            if (s == null) return this;
            return bytes(field, s.getBytes(StandardCharsets.UTF_8));
        }

        Writer message(int field, byte[] encoded) {
            return bytes(field, encoded);
        }

        byte[] toByteArray() {
            return out.toByteArray();
        }

        private void writeVarint(long v) {
            long x = v;
            while ((x & ~0x7FL) != 0) {
                out.write((int) ((x & 0x7F) | 0x80));
                x >>>= 7;
            }
            out.write((int) x);
        }
    }

    static byte[] frame(byte[] payload) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int len = payload.length;
        while ((len & ~0x7F) != 0) {
            out.write((len & 0x7F) | 0x80);
            len >>>= 7;
        }
        out.write(len);
        out.write(payload, 0, payload.length);
        return out.toByteArray();
    }

    static byte[] readFrame(java.io.InputStream in) throws IOException {
        int len = 0;
        int shift = 0;
        while (true) {
            int b = in.read();
            if (b < 0) return null;
            len |= (b & 0x7F) << shift;
            if ((b & 0x80) == 0) break;
            shift += 7;
            if (shift > 28) throw new IOException("Varint too large");
        }
        if (len > 1024 * 1024) throw new IOException("Frame too large: " + len);
        byte[] buf = new byte[len];
        int off = 0;
        while (off < len) {
            int n = in.read(buf, off, len - off);
            if (n < 0) throw new IOException("Unexpected EOF");
            off += n;
        }
        return buf;
    }

    /**
     * Reads the first field number and varint/bytes value needed for RemotePingRequest detection.
     */
    static final class Reader {
        private final byte[] buf;
        private int pos = 0;

        Reader(byte[] buf) {
            this.buf = buf;
        }

        boolean hasMore() {
            return pos < buf.length;
        }

        int readTag() {
            return (int) readVarint();
        }

        long readVarint() {
            long result = 0;
            int shift = 0;
            while (pos < buf.length) {
                int b = buf[pos++] & 0xFF;
                result |= (long) (b & 0x7F) << shift;
                if ((b & 0x80) == 0) return result;
                shift += 7;
            }
            return result;
        }

        byte[] readBytes() {
            int len = (int) readVarint();
            if (len < 0 || pos + len > buf.length) return new byte[0];
            byte[] out = new byte[len];
            System.arraycopy(buf, pos, out, 0, len);
            pos += len;
            return out;
        }

        void skip(int wireType) {
            if (wireType == 0) {
                readVarint();
            } else if (wireType == 2) {
                int len = (int) readVarint();
                pos = Math.min(buf.length, pos + Math.max(0, len));
            } else if (wireType == 1) {
                pos = Math.min(buf.length, pos + 8);
            } else if (wireType == 5) {
                pos = Math.min(buf.length, pos + 4);
            } else {
                pos = buf.length;
            }
        }
    }
}
