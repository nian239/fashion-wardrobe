package com.example.fashion.config;

import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 种子商品图：用 SVG 程序化生成服装剪影，完全本地、零外链。
 * 构图采用时尚杂志常见的「拱门展台」：拱形背景 + 柔光光斑 + 织物高光 + 落地投影，
 * 让程序生成的图片也具备商品图的完整度。
 */
@Component
public class SeedImageFactory {

    public static final String BLACK = "#2f2f33";
    public static final String WHITE = "#f3f1ec";
    public static final String BEIGE = "#d9c4a6";
    public static final String NAVY = "#31405e";
    public static final String GRAY = "#9aa0a6";
    public static final String BROWN = "#8b6b4a";
    public static final String KHAKI = "#b9a37c";
    public static final String RED = "#b4453e";
    public static final String PINK = "#e3b7b7";
    public static final String BLUE = "#6b8bb0";
    public static final String GREEN = "#6f8f74";

    public static String hex(String colorCode) {
        return switch (colorCode) {
            case "black" -> BLACK;
            case "white" -> WHITE;
            case "beige" -> BEIGE;
            case "navy" -> NAVY;
            case "gray" -> GRAY;
            case "brown" -> BROWN;
            case "khaki" -> KHAKI;
            case "red" -> RED;
            case "pink" -> PINK;
            case "blue" -> BLUE;
            case "green" -> GREEN;
            default -> GRAY;
        };
    }

    /** 生成一张 800x1000 的商品图并返回可访问的 URL（/upload/seed/xxx.svg）。 */
    public String write(Path baseDir, String slug, String category, String colorCode) {
        String color = hex(colorCode);
        String body = switch (category) {
            case "TOP" -> top(color);
            case "BOTTOM" -> bottom(color);
            case "OUTER" -> outer(color);
            case "DRESS" -> dress(color);
            case "SHOES" -> shoes(color);
            case "BAG" -> bag(color);
            default -> accessory(color);
        };
        String svg = """
                <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 800 1000" width="800" height="1000">
                  <defs>
                    <linearGradient id="bg" x1="0" y1="0" x2="0" y2="1">
                      <stop offset="0%%" stop-color="#fdfaf5"/>
                      <stop offset="62%%" stop-color="#f5ecdf"/>
                      <stop offset="100%%" stop-color="#ecdfcd"/>
                    </linearGradient>
                    <linearGradient id="arch" x1="0" y1="0" x2="0" y2="1">
                      <stop offset="0%%" stop-color="#ffffff" stop-opacity="0.75"/>
                      <stop offset="100%%" stop-color="#f3e7d6" stop-opacity="0.55"/>
                    </linearGradient>
                    <filter id="soft" x="-25%%" y="-25%%" width="150%%" height="150%%">
                      <feDropShadow dx="0" dy="16" stdDeviation="20" flood-color="#7a6a5c" flood-opacity="0.18"/>
                    </filter>
                    <filter id="blur-soft"><feGaussianBlur stdDeviation="26"/></filter>
                  </defs>
                  <rect width="800" height="1000" fill="url(#bg)"/>
                  <path d="M170 900 L170 470 Q170 240 400 240 Q630 240 630 470 L630 900 Z" fill="url(#arch)"/>
                  <ellipse cx="565" cy="255" rx="120" ry="120" fill="#ffffff" opacity="0.5" filter="url(#blur-soft)"/>
                  <ellipse cx="222" cy="700" rx="90" ry="150" fill="#e8c9a8" opacity="0.25" filter="url(#blur-soft)"/>
                  <circle cx="130" cy="180" r="7" fill="#c9a06a" opacity="0.5"/>
                  <circle cx="676" cy="150" r="5" fill="#c06a5c" opacity="0.45"/>
                  <circle cx="700" cy="620" r="6" fill="#c9a06a" opacity="0.4"/>
                  <g filter="url(#soft)">%s</g>
                  <ellipse cx="400" cy="880" rx="235" ry="34" fill="#8a6f52" opacity="0.16"/>
                  <ellipse cx="400" cy="880" rx="150" ry="20" fill="#8a6f52" opacity="0.12"/>
                </svg>
                """.formatted(body);
        try {
            Path dir = baseDir.resolve("seed");
            Files.createDirectories(dir);
            Files.write(dir.resolve(slug + ".svg"), svg.getBytes(StandardCharsets.UTF_8));
        } catch (IOException ex) {
            throw new IllegalStateException("生成种子图片失败", ex);
        }
        return "/upload/seed/" + slug + ".svg";
    }

    /** 织物高光：给衣身加一条柔和的受光面 */
    private String sheen(String c) {
        return """
                <path d="M330 300 Q355 290 380 296 L376 760 Q352 762 334 758 Z" fill="#ffffff" opacity="0.16"/>
                <path d="M470 320 Q486 330 492 348 L492 740 Q484 752 470 756 Z" fill="#000000" opacity="0.07"/>
                """.formatted(c);
    }

    private String top(String c) {
        return """
                <path d="M300 250 L400 215 L500 250 L560 300 L610 430 L540 470 L520 410 L520 780
                         Q520 800 500 800 L300 800 Q280 800 280 780 L280 410 L260 470 L190 430 L240 300 Z"
                      fill="%s" stroke="#00000018" stroke-width="2"/>
                <path d="M400 215 L400 400" stroke="#00000022" stroke-width="3" fill="none"/>
                <ellipse cx="400" cy="245" rx="42" ry="26" fill="#00000018"/>
                <circle cx="356" cy="330" r="6" fill="#00000030"/>
                <circle cx="444" cy="330" r="6" fill="#00000030"/>
                <circle cx="356" cy="410" r="6" fill="#00000030"/>
                <circle cx="444" cy="410" r="6" fill="#00000030"/>
                %s
                """.formatted(c, sheen(c));
    }

    private String bottom(String c) {
        return """
                <path d="M285 230 L515 230 L520 300 L545 800 Q546 820 525 820 L430 820 Q412 820 409 800
                         L400 520 L391 800 Q388 820 370 820 L275 820 Q254 820 255 800 L280 300 Z"
                      fill="%s" stroke="#00000018" stroke-width="2"/>
                <rect x="285" y="230" width="230" height="34" fill="#00000022"/>
                <circle cx="400" cy="258" r="7" fill="#c9a06a"/>
                <rect x="330" y="560" width="2.5" height="240" fill="#00000014"/>
                <rect x="468" y="560" width="2.5" height="240" fill="#00000014"/>
                %s
                """.formatted(c, sheen(c));
    }

    /** 外套：双排扣长风衣剪影 */
    private String outer(String c) {
        return """
                <path d="M300 240 L400 205 L500 240 L575 300 L625 520 L545 560 L520 470 L520 830
                         Q520 850 500 850 L300 850 Q280 850 280 830 L280 470 L255 560 L175 520 L225 300 Z"
                      fill="%s" stroke="#00000018" stroke-width="2"/>
                <path d="M400 205 L400 480" stroke="#00000030" stroke-width="3" fill="none"/>
                <path d="M330 320 L470 320 M330 400 L470 400 M330 480 L470 480" stroke="#00000020" stroke-width="3"/>
                <ellipse cx="400" cy="235" rx="44" ry="26" fill="#00000018"/>
                <rect x="330" y="600" width="140" height="26" rx="8" fill="#00000012"/>
                %s
                """.formatted(c, sheen(c));
    }

    /** 连衣裙：收腰 A 字裙剪影 */
    private String dress(String c) {
        return """
                <path d="M330 235 L400 210 L470 235 L505 300 L470 330 L520 830 Q522 850 500 850
                         L300 850 Q278 850 280 830 L330 330 L295 300 L330 235 Z"
                      fill="%s" stroke="#00000018" stroke-width="2"/>
                <path d="M335 400 Q400 430 465 400" stroke="#00000026" stroke-width="4" fill="none"/>
                <path d="M352 470 Q400 492 448 470" stroke="#00000018" stroke-width="3" fill="none"/>
                <ellipse cx="400" cy="240" rx="40" ry="24" fill="#00000016"/>
                %s
                """.formatted(c, sheen(c));
    }

    /** 鞋：一对简单鞋型 */
    private String shoes(String c) {
        return """
                <path d="M215 620 Q215 700 280 700 L375 700 Q400 700 400 670 L400 620 Q350 620 330 580
                         L300 560 Q215 570 215 620 Z"
                      fill="%s" stroke="#00000018" stroke-width="2"/>
                <path d="M425 620 Q425 700 490 700 L585 700 Q610 700 610 670 L610 620 Q560 620 540 580
                         L510 560 Q425 570 425 620 Z"
                      fill="%s" stroke="#00000018" stroke-width="2"/>
                <path d="M215 660 Q280 680 400 660 M425 660 Q490 680 610 660" stroke="#00000022" stroke-width="3"
                      fill="none"/>
                <path d="M242 600 Q280 585 318 594" stroke="#ffffff" stroke-width="8" stroke-linecap="round" fill="none" opacity="0.3"/>
                <path d="M452 600 Q490 585 528 594" stroke="#ffffff" stroke-width="8" stroke-linecap="round" fill="none" opacity="0.3"/>
                """.formatted(c, c);
    }

    private String bag(String c) {
        return """
                <path d="M270 400 L530 400 L560 800 Q562 820 540 820 L260 820 Q238 820 240 800 Z"
                      fill="%s" stroke="#00000018" stroke-width="2"/>
                <path d="M330 400 Q330 280 400 280 Q470 280 470 400" fill="none" stroke="%s" stroke-width="16"
                      stroke-linecap="round" opacity="0.85"/>
                <rect x="380" y="590" width="40" height="60" rx="10" fill="#ffffff" opacity="0.55"/>
                <path d="M300 440 Q296 600 306 780" stroke="#ffffff" stroke-width="10" stroke-linecap="round" fill="none" opacity="0.14"/>
                """.formatted(c, c);
    }

    private String accessory(String c) {
        return """
                <path d="M300 300 Q400 470 500 300" fill="none" stroke="%s" stroke-width="7" stroke-linecap="round"/>
                <circle cx="400" cy="545" r="70" fill="%s" stroke="#00000015" stroke-width="2"/>
                <circle cx="400" cy="545" r="46" fill="#ffffff" opacity="0.35"/>
                <circle cx="300" cy="300" r="9" fill="%s"/>
                <circle cx="500" cy="300" r="9" fill="%s"/>
                <circle cx="378" cy="524" r="14" fill="#ffffff" opacity="0.45"/>
                """.formatted(c, c, c, c);
    }
}
