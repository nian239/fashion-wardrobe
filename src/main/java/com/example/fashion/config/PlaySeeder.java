package com.example.fashion.config;

import com.example.fashion.play.domain.BadgeDefinition;
import com.example.fashion.play.domain.ChallengeActivity;
import com.example.fashion.play.repository.BadgeDefinitionMapper;
import com.example.fashion.play.repository.ChallengeActivityMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 玩法层种子：3 个预设挑战 + 徽章图鉴定义；各自独立判空，不影响存量库 */
@Component
@Order(3)
public class PlaySeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(PlaySeeder.class);

    private final ChallengeActivityMapper challengeMapper;
    private final BadgeDefinitionMapper badgeMapper;
    private final ObjectMapper objectMapper;

    public PlaySeeder(ChallengeActivityMapper challengeMapper, BadgeDefinitionMapper badgeMapper,
                      ObjectMapper objectMapper) {
        this.challengeMapper = challengeMapper;
        this.badgeMapper = badgeMapper;
        this.objectMapper = objectMapper;
    }

    @Override
    public void run(String... args) {
        seedBadges();
        seedChallenges();
    }

    private void seedBadges() {
        if (badgeMapper.countAll() == 0) {
            badge("CHALLENGE_MINIMAL", "通勤极简达人", "完成通勤极简挑战，风格与色彩都在线", "challenge", "CHALLENGE", 1);
            badge("CHALLENGE_COLOR", "配色炼金术师", "完成色彩和谐挑战", "palette", "CHALLENGE", 1);
            badge("CHALLENGE_DATE", "约会造型师", "完成周末约会挑战", "heart", "CHALLENGE", 1);
            badge("RANKING_TOP10", "榜单新秀", "客观分首次进入搭配榜 Top 10", "trophy", "RANKING", 10);
            badge("STYLE_COLLECTOR_3", "风格收集者", "同一风格标签收藏满 3 件", "sparkle", "COLLECTION", 3);
            badge("WISHLIST_10", "心动收藏家", "想买收藏累计满 10 件", "heart", "COLLECTION", 10);
            badge("WARDROBE_20", "衣橱初成", "衣橱衣物满 20 件", "hanger", "WARDROBE", 20);
            badge("WARDROBE_50", "衣橱大师", "衣橱衣物满 50 件", "crown", "WARDROBE", 50);
            badge("OUTFIT_5", "搭配熟练工", "累计保存 5 套搭配", "layers", "WARDROBE", 5);
            log.info("badge_seed_done count={}", badgeMapper.countAll());
        } else {
            log.info("badge_seed_skipped reason=already_exists");
        }
        seedCreatorBadge();
    }

    /** 种草姬定义幂等补种：老库已有徽章时也能拿到 CREATOR，不触碰任何表结构 */
    private void seedCreatorBadge() {
        if (badgeMapper.findByCode("CREATOR") != null) {
            log.info("badge_seed_creator_skipped reason=already_exists");
            return;
        }
        badge("CREATOR", "种草姬", "发布 3 篇已过审内容或累计获赞 20，社区内容身份标识", "sparkle", "COMMUNITY", 3);
        log.info("badge_seed_creator_done code=CREATOR");
    }

    private void badge(String code, String name, String description, String icon, String type, int value) {
        BadgeDefinition def = new BadgeDefinition();
        def.setCode(code);
        def.setName(name);
        def.setDescription(description);
        def.setIconKey(icon);
        def.setCriteriaType(type);
        def.setCriteriaValue(value);
        badgeMapper.insert(def);
    }

    private void seedChallenges() {
        if (challengeMapper.countAll() > 0) {
            log.info("challenge_seed_skipped reason=already_exists");
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        challenge("通勤极简一周挑战",
                "从自己的衣橱选 2-5 件，按极简风格 + 通勤场合提交；客观分达到 70 即达标。",
                "规则引擎按风格一致性 30% / 色彩和谐 40% / 场合契合 30% 计算，点赞不参与分数。",
                requirements(70, "minimal", "COMMUTE", List.of(), 30, 40, 30),
                "CHALLENGE_MINIMAL", "NORMAL", "ONGOING", now.minusHours(1), now.plusDays(7));
        challenge("色彩和谐搭配赛",
                "用米色、藏蓝等低冲突色系组一套，客观分达到 75 即达标。",
                "复用 AI 造型师的 color_harmony 双向矩阵；配色冲突会在结果里直接点名。",
                requirements(75, null, null, List.of("beige", "navy"), 20, 60, 20),
                "CHALLENGE_COLOR", "HARD", "ONGOING", now.minusHours(1), now.plusDays(14));
        challenge("周末约会穿搭赛（已结束）",
                "甜美风格 + 约会场合，客观分达到 65 即达标；赛事榜只按客观分排序。",
                "已结束挑战可查看赛事榜与参与者 LOOK，获赞数只展示不影响名次。",
                requirements(65, "sweet", "DATE", List.of(), 30, 40, 30),
                "CHALLENGE_DATE", "EASY", "ENDED", now.minusDays(14), now.minusDays(1));
        log.info("challenge_seed_done count={}", challengeMapper.countAll());
    }

    private void challenge(String title, String rule, String description, String requirements,
                           String badgeCode, String difficulty, String status,
                           LocalDateTime start, LocalDateTime end) {
        ChallengeActivity challenge = new ChallengeActivity();
        challenge.setTitle(title);
        challenge.setRule(rule);
        challenge.setDescription(description);
        challenge.setAttrRequirements(requirements);
        challenge.setBadgeCode(badgeCode);
        challenge.setDifficulty(difficulty);
        challenge.setStatus(status);
        challenge.setStartAt(start);
        challenge.setEndAt(end);
        challengeMapper.insert(challenge);
    }

    private String requirements(int threshold, String style, String occasion, List<String> colors,
                                int ws, int wc, int wo) {
        Map<String, Object> req = new LinkedHashMap<>();
        req.put("threshold", threshold);
        Map<String, Object> weights = new LinkedHashMap<>();
        weights.put("STYLE", ws);
        weights.put("COLOR", wc);
        weights.put("OCCASION", wo);
        req.put("weights", weights);
        if (style != null) req.put("requiredStyle", style);
        if (occasion != null) req.put("requiredOccasion", occasion);
        if (!colors.isEmpty()) req.put("requiredColors", colors);
        try {
            return objectMapper.writeValueAsString(req);
        } catch (Exception ex) {
            throw new IllegalStateException("挑战规则序列化失败", ex);
        }
    }
}
