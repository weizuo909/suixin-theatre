package io.github.weizuo909.suixintheatre;

import java.io.*;
import java.net.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;

/** Reads the MP4 track header through bounded range requests, without downloading a movie. */
final class Mp4Dimensions {
    private static final int MAX_MOOV = 2 * 1024 * 1024;
    static int[] read(String url, String referer) throws IOException {
        long deadline = System.nanoTime() + 18_000_000_000L, offset = 0;
        for (int box = 0; box < 24; box++) {
            byte[] head = range(url, referer, offset, 16, deadline);
            long size = uint(head, 0);
            int header = 8;
            if (size == 1) { size = ByteBuffer.wrap(head).getLong(8); header = 16; }
            if (size < header || size > 8L * 1024 * 1024 * 1024) throw new IOException("视频头格式不支持");
            if ("moov".equals(type(head, 4))) {
                if (size > MAX_MOOV) throw new IOException("视频头过大");
                return parse(range(url, referer, offset, (int) size, deadline));
            }
            offset += size;
        }
        throw new IOException("未找到视频尺寸");
    }
    private static byte[] range(String url, String referer, long offset, int length, long deadline) throws IOException {
        if (Thread.currentThread().isInterrupted() || System.nanoTime() >= deadline) throw new InterruptedIOException();
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        int remaining = (int) Math.max(1, Math.min(6000, (deadline - System.nanoTime()) / 1_000_000));
        c.setConnectTimeout(remaining); c.setReadTimeout(remaining); c.setInstanceFollowRedirects(true);
        c.setRequestProperty("Range", "bytes=" + offset + "-" + (offset + length - 1));
        c.setRequestProperty("Accept-Encoding", "identity");
        c.setRequestProperty("User-Agent", WebCatalog.UA); c.setRequestProperty("Referer", referer);
        try {
            int status = c.getResponseCode();
            if (status != 206 && !(status == 200 && offset == 0)) throw new IOException("视频不支持尺寸读取");
            String contentRange=c.getHeaderField("Content-Range");
            if (status == 206 && (contentRange==null||!contentRange.startsWith("bytes " + offset + "-"))) throw new IOException("视频范围响应不匹配");
            byte[] data = new byte[length]; int read = 0;
            try (InputStream in = c.getInputStream()) {
                while (read < length) {
                    if (Thread.currentThread().isInterrupted() || System.nanoTime() >= deadline) throw new InterruptedIOException();
                    int count = in.read(data, read, length - read);
                    if (count < 0) throw new EOFException();
                    read += count;
                }
            }
            return data;
        } finally { c.disconnect(); }
    }
    static long uint(byte[] data, int at) { return ByteBuffer.wrap(data).getInt(at) & 0xffffffffL; }
    private static String type(byte[] data, int at) { return new String(data, at, 4, StandardCharsets.US_ASCII); }
    static int[] parse(byte[] data) throws IOException { return boxes(data, 0, data.length, 0); }
    private static int[] boxes(byte[] data, int from, int end, int depth) throws IOException {
        if (depth > 4) throw new IOException("视频头嵌套过深");
        int[] best = {0, 0};
        for (int at = from; at + 8 <= end;) {
            long size = uint(data, at); int header = 8;
            if (size == 1) { if (at + 16 > end) throw new IOException("截断的视频头"); size = ByteBuffer.wrap(data).getLong(at + 8); header = 16; }
            if (size == 0) size = end - at;
            if (size < header || size > end - at) throw new IOException("损坏的视频头");
            String name = type(data, at + 4); int start = at + header, stop = at + (int) size;
            int[] found = {0, 0};
            if (name.equals("moov") || name.equals("trak")) found = boxes(data, start, stop, depth + 1);
            else if (name.equals("tkhd") && stop > start) {
                int version = data[start] & 255, matrix = start + (version == 1 ? 52 : 40);
                if (version > 1 || matrix + 44 > stop) throw new IOException("视频尺寸字段不完整");
                ByteBuffer b = ByteBuffer.wrap(data);
                double w = uint(data, matrix + 36) / 65536.0, h = uint(data, matrix + 40) / 65536.0;
                double a = b.getInt(matrix) / 65536.0, bb = b.getInt(matrix + 4) / 65536.0;
                double cc = b.getInt(matrix + 12) / 65536.0, d = b.getInt(matrix + 16) / 65536.0;
                found = new int[]{(int) Math.round(Math.abs(a * w) + Math.abs(cc * h)), (int) Math.round(Math.abs(bb * w) + Math.abs(d * h))};
                if (found[0] > 32768 || found[1] > 32768) throw new IOException("视频尺寸无效");
            }
            if ((long) found[0] * found[1] > (long) best[0] * best[1]) best = found;
            at = stop;
        }
        return best;
    }
}
