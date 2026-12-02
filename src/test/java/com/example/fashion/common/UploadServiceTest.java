package com.example.fashion.common;

import com.example.fashion.config.AppProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 上传安全：按文件魔数判定真实类型，拒绝 SVG / 伪装文件；dataURL meta 与真实字节一致。
 */
class UploadServiceTest {

    private static final byte[] PNG_BYTES = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==");

    private UploadService service() {
        AppProperties props = new AppProperties();
        props.setUploadDir("./target/test-upload");
        return new UploadService(props);
    }

    @Test
    @DisplayName("PNG 按魔数通过并返回 /upload 地址")
    void pngAccepted() {
        MockMultipartFile file = new MockMultipartFile("file", "a.png", "image/png", PNG_BYTES);
        String url = service().save(file);
        assertTrue(url.startsWith("/upload/"), "应返回 /upload 地址，实际: " + url);
    }

    @Test
    @DisplayName("MP4 按 ftyp 魔数通过并返回 /upload 地址")
    void mp4Accepted() {
        byte[] mp4 = new byte[] {0, 0, 0, 0x18, 'f', 't', 'y', 'p', 'i', 's', 'o', 'm', 0, 0, 0, 0};
        MockMultipartFile file = new MockMultipartFile("file", "a.mp4", "video/mp4", mp4);
        String url = service().saveVideo(file);
        assertTrue(url.startsWith("/upload/") && url.endsWith(".mp4"), "应返回 /upload 地址，实际: " + url);
    }

    @Test
    @DisplayName("伪装成 video/mp4 的文本文件被拒")
    void fakeVideoRejected() {
        MockMultipartFile file = new MockMultipartFile("file", "a.mp4", "video/mp4",
                "not really a video".getBytes(StandardCharsets.UTF_8));
        BizException ex = assertThrows(BizException.class, () -> service().saveVideo(file));
        assertEquals(ErrorCode.BAD_REQUEST, ex.getCode());
    }

    @Test
    @DisplayName("伪装成 image/png 的文本文件被拒")
    void fakeImageRejected() {
        byte[] content = "not really an image".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile("file", "a.png", "image/png", content);
        BizException ex = assertThrows(BizException.class, () -> service().save(file));
        assertEquals(ErrorCode.BAD_REQUEST, ex.getCode());
    }

    @Test
    @DisplayName("SVG 被拒（防同源脚本执行）")
    void svgRejected() {
        byte[] content = "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>"
                .getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile("file", "a.svg", "image/svg+xml", content);
        BizException ex = assertThrows(BizException.class, () -> service().save(file));
        assertTrue(ex.getMessage().contains("SVG"), "应明确提示 SVG 不支持: " + ex.getMessage());
    }

    @Test
    @DisplayName("dataURL meta 与真实字节不一致被拒")
    void dataUrlMismatchRejected() {
        String dataUrl = "data:image/png;base64," + Base64.getEncoder().encodeToString(PNG_BYTES);
        // 声明 png 但实际内容是文本 → 会被魔数校验拦下
        String fake = "data:image/png;base64," + Base64.getEncoder().encodeToString("hello".getBytes(StandardCharsets.UTF_8));
        assertThrows(BizException.class, () -> service().saveDataUrl(fake));
        // 声明与真实一致 → 通过
        assertTrue(service().saveDataUrl(dataUrl).startsWith("/upload/"));
    }
}
