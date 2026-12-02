package com.example.fashion.common;

import com.example.fashion.config.AppProperties;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.UUID;

/**
 * 本地图片存储：不使用任何第三方对象存储/付费 API。
 * 文件名统一为 UUID，杜绝路径穿越。
 * <p>
 * <b>安全要点</b>：只按文件魔数（magic number）判定真实类型，不信任客户端给的 Content-Type；
 * 拒绝 SVG（SVG 同源可直接执行脚本，构成存储型 XSS）。dataURL 也会校验 meta 与真实字节一致。
 */
@Service
public class UploadService {

    /** 单文件上限 8MB */
    public static final long MAX_FILE_BYTES = 8L * 1024 * 1024;
    /** 买家秀视频单文件上限 20MB */
    public static final long MAX_VIDEO_BYTES = 20L * 1024 * 1024;

    private final Path baseDir;

    public UploadService(AppProperties props) {
        this.baseDir = Paths.get(props.getUploadDir()).toAbsolutePath().normalize();
        try {
            Files.createDirectories(baseDir);
        } catch (IOException ex) {
            throw new IllegalStateException("无法创建上传目录：" + baseDir, ex);
        }
    }

    public String save(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BizException("请选择要上传的图片");
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw new BizException("图片不能超过 8MB");
        }
        byte[] bytes = fileBytesSafely(file);
        return write(bytes, detectExtension(bytes));
    }

    /**
     * 保存买家秀视频。只按魔数判定，拒绝伪装成视频的其它文件；
     * 不使用 dataURL（20MB 视频走 base64 会膨胀到 27MB，超过请求体限制）。
     *
     * @return /upload/yyyyMM/uuid.mp4|webm|mov
     */
    public String saveVideo(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BizException("请选择要上传的视频");
        }
        if (file.getSize() > MAX_VIDEO_BYTES) {
            throw new BizException("视频不能超过 20MB");
        }
        byte[] bytes = fileBytesSafely(file);
        return write(bytes, detectVideoExtension(bytes));
    }

    /** 按魔数识别 MP4 / WebM / QuickTime，其余一律拒绝 */
    private String detectVideoExtension(byte[] bytes) {
        if (bytes == null || bytes.length < 12) {
            throw new BizException("视频内容为空或已损坏");
        }
        // ISO BMFF: 偏移 4 处为 "ftyp"，brand 为 qt 时是 QuickTime
        if (bytes[4] == 'f' && bytes[5] == 't' && bytes[6] == 'y' && bytes[7] == 'p') {
            return bytes[8] == 'q' && bytes[9] == 't' ? "mov" : "mp4";
        }
        // WebM / Matroska: EBML 头 1A 45 DF A3
        if ((bytes[0] & 0xFF) == 0x1A && (bytes[1] & 0xFF) == 0x45
                && (bytes[2] & 0xFF) == 0xDF && (bytes[3] & 0xFF) == 0xA3) {
            return "webm";
        }
        throw new BizException("仅支持 mp4 / webm / mov 格式的视频");
    }

    /**
     * 保存前端 Canvas 合成图（dataURL 形式），用于搭配预览。
     */
    public String saveDataUrl(String dataUrl) {
        if (dataUrl == null || dataUrl.isBlank()) {
            throw new BizException("预览图为空");
        }
        int comma = dataUrl.indexOf(',');
        if (!dataUrl.startsWith("data:image/") || comma < 0) {
            throw new BizException("预览图格式不正确");
        }
        String meta = dataUrl.substring(5, comma).toLowerCase();
        if (meta.contains("svg")) {
            throw new BizException("不支持 SVG 格式的图片");
        }
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(dataUrl.substring(comma + 1).getBytes(StandardCharsets.UTF_8));
        } catch (IllegalArgumentException ex) {
            throw new BizException("预览图编码不合法");
        }
        if (bytes.length > MAX_FILE_BYTES) {
            throw new BizException("预览图不能超过 8MB");
        }
        // meta 声明的类型必须与真实字节一致，否则拒绝
        String detected = detectExtension(bytes);
        String declared = meta.contains("png") ? "png" : meta.contains("jpeg") || meta.contains("jpg")
                ? "jpg" : meta.contains("gif") ? "gif" : meta.contains("webp") ? "webp" : "";
        if (!declared.isEmpty() && !declared.equals(detected)) {
            throw new BizException("图片内容与声明格式不一致，已拒绝上传");
        }
        return write(bytes, detected);
    }

    private byte[] fileBytesSafely(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException ex) {
            throw new BizException("读取上传文件失败");
        }
    }

    /**
     * 按文件魔数判定真实图片类型。
     * @return jpg / png / gif / webp
     * @throws BizException 非白名单类型或 SVG 一律拒绝
     */
    private String detectExtension(byte[] bytes) {
        if (bytes == null || bytes.length < 12) {
            throw new BizException("图片内容为空或已损坏");
        }
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if ((bytes[0] & 0xFF) == 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4E && bytes[3] == 0x47
                && bytes[4] == 0x0D && bytes[5] == 0x0A && bytes[6] == 0x1A && bytes[7] == 0x0A) {
            return "png";
        }
        // JPEG: FF D8 FF
        if ((bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF) {
            return "jpg";
        }
        // GIF: "GIF8"
        if (bytes[0] == 'G' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == '8') {
            return "gif";
        }
        // WebP: "RIFF" .... "WEBP"
        if (bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P') {
            return "webp";
        }
        // SVG 是文本 XML：显式拒绝，避免同源脚本执行
        String head = new String(bytes, 0, Math.min(bytes.length, 512), StandardCharsets.UTF_8).toLowerCase();
        if (head.contains("<svg") || head.contains("<?xml") && head.contains("svg")) {
            throw new BizException("不支持 SVG 格式的图片，请上传 jpg/png/webp/gif");
        }
        throw new BizException("仅支持 jpg/png/webp/gif 格式的图片");
    }

    private String write(byte[] bytes, String ext) {
        String month = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMM"));
        Path dir = baseDir.resolve(month);
        String name = UUID.randomUUID().toString().replace("-", "") + "." + ext;
        try {
            Files.createDirectories(dir);
            Files.write(dir.resolve(name), bytes);
        } catch (IOException ex) {
            throw new BizException("保存图片失败，请稍后重试");
        }
        return "/upload/" + month + "/" + name;
    }
}
