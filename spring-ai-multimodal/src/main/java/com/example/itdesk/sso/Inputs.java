package com.example.itdesk.sso;

import java.io.*;
import java.util.*;
import javax.imageio.ImageIO;
import javax.sound.sampled.*;
import org.springframework.ai.content.Media;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.util.MimeTypeUtils;
import org.springframework.web.multipart.MultipartFile;

final class Inputs {
    private Inputs() {}
    static void require(boolean ok, String why) {
        if (!ok) throw new IllegalArgumentException(why);
    }

    static Media image(MultipartFile file) throws IOException {
        require(file.getSize() <= 4 * 1024 * 1024, "每张截图最多 4 MB");
        byte[] bytes = file.getBytes();
        // 看实际文件头，先检查尺寸再解码。不要信任文件名或请求声明的 MIME。
        try (var input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(input);
            require(readers.hasNext(), "请上传 PNG 或 JPEG 截图");
            var reader = readers.next();
            try {
                reader.setInput(input);
                String type = reader.getFormatName().toLowerCase(Locale.ROOT);
                require(Set.of("png", "jpeg").contains(type), "只接受 PNG 或 JPEG");
                require((long) reader.getWidth(0) * reader.getHeight(0) <= 12_000_000,
                    "图片超过 1200 万像素");
                reader.read(0); // 完整解码一次，拒绝损坏的文件
                var mime = type.equals("png") ? MimeTypeUtils.IMAGE_PNG : MimeTypeUtils.IMAGE_JPEG;
                return new Media(mime, new ByteArrayResource(bytes));
            } finally {
                reader.dispose();
            }
        }
    }

    static String wave(MultipartFile file) throws IOException {
        var bytes = file.getBytes();
        try (var in = new ByteArrayInputStream(bytes)) {
            var wav = AudioSystem.getAudioFileFormat(in);
            var format = wav.getFormat();
            require(wav.getType().equals(AudioFileFormat.Type.WAVE)
                && format.getEncoding().equals(AudioFormat.Encoding.PCM_SIGNED)
                && format.getSampleSizeInBits() == 16 && format.getChannels() == 1
                && format.getSampleRate() == 16000, "请上传 16 kHz 单声道 16 位 PCM WAV");
            require(wav.getFrameLength() > 0 && wav.getFrameLength() <= 30 * 16000
                && bytes.length <= 1_000_000, "录音须在 30 秒以内");
        } catch (UnsupportedAudioFileException e) {
            throw new IllegalArgumentException("无法识别 WAV 录音");
        }
        return "data:audio/wav;base64," + Base64.getEncoder().encodeToString(bytes);
    }
}
