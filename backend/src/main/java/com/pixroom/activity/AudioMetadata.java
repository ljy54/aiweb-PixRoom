package com.pixroom.activity;

import com.pixroom.common.exception.ApiException;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Map;
import java.util.Set;

/** Reads duration from the uploaded container. Browser metadata is only a preflight. */
final class AudioMetadata {
    private static final Map<String, Set<String>> TYPES = Map.of(
            "mp3", Set.of("audio/mpeg", "audio/mp3"),
            "m4a", Set.of("audio/mp4", "audio/x-m4a", "audio/m4a", "video/mp4"),
            "ogg", Set.of("audio/ogg", "application/ogg"),
            "wav", Set.of("audio/wav", "audio/wave", "audio/x-wav", "audio/vnd.wave"));
    private static final int[] MPEG1_RATES = {0,32,40,48,56,64,80,96,112,128,160,192,224,256,320};
    private static final int[] MPEG2_RATES = {0,8,16,24,32,40,48,56,64,80,96,112,128,144,160};
    private static final int[] SAMPLE_RATES = {44100,48000,32000};

    record Info(String mime, long durationMs) {}

    static Info read(String extension, String mime, byte[] bytes) {
        var accepted = TYPES.get(extension);
        if (accepted == null || (mime != null && !mime.equals("application/octet-stream") && !accepted.contains(mime))) {
            throw invalid("请选择 MP3、M4A、OGG 或 WAV 音频");
        }
        ByteBuffer data = ByteBuffer.wrap(bytes);
        double seconds;
        String canonical;
        try {
            switch (extension) {
                case "mp3" -> { canonical = "audio/mpeg"; seconds = mp3(data); }
                case "m4a" -> { canonical = "audio/mp4"; seconds = m4a(data); }
                case "ogg" -> { canonical = "audio/ogg"; seconds = ogg(data.order(ByteOrder.LITTLE_ENDIAN)); }
                case "wav" -> { canonical = "audio/wav"; seconds = wav(data.order(ByteOrder.LITTLE_ENDIAN)); }
                default -> throw invalid("音频格式不支持");
            }
        } catch (IndexOutOfBoundsException | IllegalArgumentException e) {
            throw invalid("无法读取音频时长，请检查文件格式");
        }
        if (!Double.isFinite(seconds) || seconds <= 0) throw invalid("无法读取音频时长，请检查文件格式");
        if (seconds > 900) throw invalid("音频不能超过 15 分钟");
        return new Info(canonical, Math.max(1, Math.round(seconds * 1000)));
    }

    private static double wav(ByteBuffer data) {
        if (!tag(data, 0, "RIFF") || !tag(data, 8, "WAVE")) return 0;
        long byteRate = 0, audioBytes = 0;
        for (int i = 12; i <= data.limit() - 8;) {
            long size = uint(data, i + 4);
            int start = i + 8;
            if (size > data.limit() - start) return 0;
            if (tag(data, i, "fmt ") && size >= 16) {
                long sampleRate = uint(data, start + 4);
                int blockAlign = Short.toUnsignedInt(data.getShort(start + 12));
                byteRate = uint(data, start + 8);
                if (byteRate != sampleRate * blockAlign) return 0;
            }
            if (tag(data, i, "data")) audioBytes += size;
            i = (int) (start + size + (size & 1));
        }
        return (double) audioBytes / byteRate;
    }

    private static double mp3(ByteBuffer data) {
        int start = 0;
        if (tag(data, 0, "ID3") && data.limit() >= 10) {
            start = 10;
            for (int i = 6; i < 10; i++) {
                int value = Byte.toUnsignedInt(data.get(i));
                if (value > 127) return 0;
                start += value << (7 * (9 - i));
            }
            if ((data.get(5) & 16) != 0) start += 10;
        }
        double duration = 0;
        for (int i = start; i < data.limit();) {
            if (data.limit() - i == 128 && tag(data, i, "TAG")) break;
            if (i > data.limit() - 4) return 0;
            int h = data.getInt(i);
            int version = (h >>> 19) & 3, layer = (h >>> 17) & 3;
            int bitrate = (h >>> 12) & 15, rateIndex = (h >>> 10) & 3;
            if ((h & 0xffe00000) != 0xffe00000 || version == 1 || layer != 1
                    || bitrate == 0 || bitrate == 15 || rateIndex == 3) return 0;
            boolean mpeg1 = version == 3;
            int rate = SAMPLE_RATES[rateIndex] / (mpeg1 ? 1 : version == 2 ? 2 : 4);
            int bits = (mpeg1 ? MPEG1_RATES : MPEG2_RATES)[bitrate] * 1000;
            int size = (mpeg1 ? 144 : 72) * bits / rate + ((h >>> 9) & 1);
            if (size > data.limit() - i) return 0;
            duration += (mpeg1 ? 1152d : 576d) / rate;
            i += size;
        }
        return duration;
    }

    private static double ogg(ByteBuffer data) {
        double duration = 0;
        int rate = 0, serial = 0, preSkip = 0;
        for (int i = 0; i < data.limit();) {
            if (i > data.limit() - 27 || !tag(data, i, "OggS") || data.get(i + 4) != 0) return 0;
            int count = Byte.toUnsignedInt(data.get(i + 26));
            int start = i + 27 + count, size = 0;
            if (start > data.limit()) return 0;
            for (int j = i + 27; j < start; j++) size += Byte.toUnsignedInt(data.get(j));
            if (size > data.limit() - start) return 0;
            int flags = data.get(i + 5), pageSerial = data.getInt(i + 14);
            if ((flags & 2) != 0 && rate == 0) {
                serial = pageSerial;
                if (size >= 19 && tag(data, start, "OpusHead")) {
                    rate = 48000;
                    preSkip = Short.toUnsignedInt(data.getShort(start + 10));
                } else if (size >= 30 && data.get(start) == 1 && tag(data, start + 1, "vorbis")) {
                    rate = data.getInt(start + 12);
                    preSkip = 0;
                }
            }
            if (rate <= 0 || serial != pageSerial) return 0;
            if ((flags & 4) != 0) {
                long granule = data.getLong(i + 6);
                if (granule <= preSkip) return 0;
                duration += (double) (granule - preSkip) / rate;
                rate = 0;
            }
            i = start + size;
        }
        return rate == 0 ? duration : 0;
    }

    private record Box(int start, int end) {}

    private static Box box(ByteBuffer data, int start, int end, String type) {
        for (int i = start; i <= end - 8;) {
            long size = uint(data, i);
            int header = 8;
            if (size == 1) {
                if (i > end - 16) return null;
                size = data.getLong(i + 8);
                header = 16;
            } else if (size == 0) size = end - i;
            if (size < header || size > end - i) return null;
            if (tag(data, i + 4, type)) return new Box(i + header, i + (int) size);
            i += (int) size;
        }
        return null;
    }

    private static double m4a(ByteBuffer data) {
        Box movie = box(data, 0, data.limit(), "moov");
        Box samples = box(data, 0, data.limit(), "mdat");
        if (movie == null || samples == null || samples.start == samples.end) return 0;
        boolean audio = false;
        for (Box track = box(data, movie.start, movie.end, "trak"); track != null;
             track = box(data, track.end, movie.end, "trak")) {
            Box media = box(data, track.start, track.end, "mdia");
            Box handler = media == null ? null : box(data, media.start, media.end, "hdlr");
            if (handler == null || handler.end - handler.start < 12) return 0;
            if (tag(data, handler.start + 8, "vide")) return 0;
            audio |= tag(data, handler.start + 8, "soun");
        }
        Box header = box(data, movie.start, movie.end, "mvhd");
        if (!audio || header == null || header.start >= header.end) return 0;
        int version = data.get(header.start);
        if (version == 0 && header.end - header.start >= 20) {
            return (double) uint(data, header.start + 16) / uint(data, header.start + 12);
        }
        if (version == 1 && header.end - header.start >= 32) {
            return (double) data.getLong(header.start + 24) / uint(data, header.start + 20);
        }
        return 0;
    }

    private static long uint(ByteBuffer data, int at) {
        return Integer.toUnsignedLong(data.getInt(at));
    }

    private static boolean tag(ByteBuffer data, int at, String value) {
        if (at < 0 || at > data.limit() - value.length()) return false;
        for (int i = 0; i < value.length(); i++) {
            if (data.get(at + i) != value.charAt(i)) return false;
        }
        return true;
    }

    static ApiException invalid(String message) {
        return new ApiException(42200, 422, message);
    }
}
