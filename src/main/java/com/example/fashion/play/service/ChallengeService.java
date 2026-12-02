package com.example.fashion.play.service;

import com.example.fashion.common.BizException;
import com.example.fashion.play.domain.ChallengeActivity;
import com.example.fashion.play.domain.ChallengeAttempt;
import com.example.fashion.play.domain.ScoreResult;
import com.example.fashion.play.repository.ChallengeActivityMapper;
import com.example.fashion.play.repository.ChallengeAttemptMapper;
import com.example.fashion.wardrobe.domain.WardrobeItem;
import com.example.fashion.wardrobe.repository.WardrobeItemMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 场景化挑战：单机闯关先行，社区赛事只按客观分排榜，点赞仅展示 */
@Service
public class ChallengeService {

    private final ChallengeActivityMapper activityMapper;
    private final ChallengeAttemptMapper attemptMapper;
    private final WardrobeItemMapper itemMapper;
    private final ScoreEngine engine;
    private final BadgeService badgeService;
    private final ObjectMapper objectMapper;

    public ChallengeService(ChallengeActivityMapper activityMapper, ChallengeAttemptMapper attemptMapper,
                            WardrobeItemMapper itemMapper, ScoreEngine engine, BadgeService badgeService,
                            ObjectMapper objectMapper) {
        this.activityMapper = activityMapper;
        this.attemptMapper = attemptMapper;
        this.itemMapper = itemMapper;
        this.engine = engine;
        this.badgeService = badgeService;
        this.objectMapper = objectMapper;
    }

    /* ---------------- 查询 ---------------- */

    public List<Map<String, Object>> list(String status, Long viewerId) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (ChallengeActivity challenge : activityMapper.findAll(status == null || status.isBlank() ? null : status)) {
            out.add(view(challenge, viewerId));
        }
        return out;
    }

    public Map<String, Object> detail(Long id, Long viewerId) {
        return view(requireChallenge(id), viewerId);
    }

    /* ---------------- ADMIN 维护 ---------------- */

    @Transactional
    public Map<String, Object> create(ChallengeActivity challenge) {
        normalize(challenge);
        activityMapper.insert(challenge);
        return view(requireChallenge(challenge.getId()), null);
    }

    @Transactional
    public Map<String, Object> update(Long id, ChallengeActivity challenge) {
        requireChallenge(id);
        challenge.setId(id);
        normalize(challenge);
        activityMapper.update(challenge);
        return view(requireChallenge(id), null);
    }

    @Transactional
    public boolean changeStatus(Long id, String status) {
        requireChallenge(id);
        String st = status == null ? "" : status.trim().toUpperCase();
        if (!List.of("DRAFT", "ONGOING", "ENDED").contains(st)) {
            throw new BizException("挑战状态只能是 DRAFT / ONGOING / ENDED");
        }
        if ("ENDED".equals(st)) {
            activityMapper.updateStatus(id, st);
            return true;
        }
        return activityMapper.updateStatus(id, st) > 0;
    }

    @Transactional
    public boolean delete(Long id) {
        requireChallenge(id);
        return activityMapper.delete(id) > 0;
    }

    /* ---------------- 单机闯关 ---------------- */

    @Transactional
    public Map<String, Object> attempt(Long userId, Long challengeId, List<Long> clothingIds) {
        ChallengeActivity challenge = requireChallenge(challengeId);
        if (!"ONGOING".equals(challenge.getStatus())) {
            throw BizException.conflict("挑战未在进行中");
        }
        if (clothingIds == null || clothingIds.size() < 2) {
            throw new BizException("每次挑战至少选择 2 件衣物");
        }
        Map<String, Object> requirements = parseObject(challenge.getAttrRequirements());
        ScoreResult result = engine.score(clothingIds, requirements);
        int threshold = requirements.get("threshold") == null ? 70 : ((Number) requirements.get("threshold")).intValue();
        boolean passed = result.getTotalScore() >= threshold;

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("dimensionScores", result.getDimensionScores());
        detail.put("suggestions", result.getSuggestions());
        detail.put("requirementCheck", result.getExtras().get("requirementCheck"));
        detail.put("threshold", threshold);
        detail.put("passed", passed);

        ChallengeAttempt attempt = new ChallengeAttempt();
        attempt.setChallengeId(challengeId);
        attempt.setUserId(userId);
        attempt.setClothingIds(write(clothingIds));
        attempt.setTotalScore(result.getTotalScore());
        attempt.setPassed(passed);
        attempt.setResult(write(detail));
        attemptMapper.insert(attempt);

        boolean badgeGranted = false;
        if (passed && challenge.getBadgeCode() != null && !challenge.getBadgeCode().isBlank()) {
            badgeGranted = badgeService.grant(userId, challenge.getBadgeCode(), "CHALLENGE", attempt.getId());
        }
        List<ChallengeAttempt> mine = attemptMapper.listByChallengeAndUser(challengeId, userId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("attemptId", attempt.getId());
        out.put("challengeId", challengeId);
        out.put("totalScore", result.getTotalScore());
        out.put("bestScore", mine.stream().mapToInt(ChallengeAttempt::getTotalScore).max().orElse(0));
        out.put("attempts", mine.size());
        out.put("passed", passed);
        out.put("threshold", threshold);
        out.put("badgeGranted", badgeGranted);
        out.put("result", detail);
        return out;
    }

    /* ---------------- 社区赛事榜 ---------------- */

    public List<Map<String, Object>> leaderboard(Long challengeId, Long viewerId) {
        ChallengeActivity challenge = requireChallenge(challengeId);
        if (!"ENDED".equals(challenge.getStatus())) {
            throw BizException.conflict("挑战未结束，赛事榜尚未生成");
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> row : attemptMapper.leaderboardRows(challengeId)) {
            Long userId = ((Number) row.get("userId")).longValue();
            ChallengeAttempt best = attemptMapper.bestAttempt(challengeId, userId);
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("userId", userId);
            view.put("author", mask(row.get("nickname"), row.get("username")));
            view.put("bestScore", row.get("bestScore"));
            view.put("likeCount", attemptMapper.sumLikesByUser(userId));
            view.put("mine", viewerId != null && viewerId.equals(userId));
            view.put("look", look(best == null ? List.of() : parseIds(best.getClothingIds())));
            out.add(view);
        }
        return out;
    }

    /* ---------------- 工具 ---------------- */

    private ChallengeActivity requireChallenge(Long id) {
        ChallengeActivity challenge = activityMapper.findById(id);
        if (challenge == null) throw BizException.notFound("挑战不存在");
        return challenge;
    }

    private void normalize(ChallengeActivity challenge) {
        if (challenge.getTitle() == null || challenge.getTitle().isBlank()) {
            throw new BizException("挑战标题不能为空");
        }
        if (challenge.getStatus() == null || challenge.getStatus().isBlank()) {
            challenge.setStatus("DRAFT");
        }
        if (challenge.getDifficulty() == null || challenge.getDifficulty().isBlank()) {
            challenge.setDifficulty("NORMAL");
        }
        if (challenge.getAttrRequirements() == null || challenge.getAttrRequirements().isBlank()) {
            challenge.setAttrRequirements("{\"threshold\":70}");
        }
    }

    private Map<String, Object> view(ChallengeActivity challenge, Long viewerId) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", challenge.getId());
        out.put("title", challenge.getTitle());
        out.put("rule", challenge.getRule());
        out.put("description", challenge.getDescription());
        out.put("attrRequirements", parseObject(challenge.getAttrRequirements()));
        out.put("badgeCode", challenge.getBadgeCode());
        out.put("difficulty", challenge.getDifficulty());
        out.put("startAt", challenge.getStartAt());
        out.put("endAt", challenge.getEndAt());
        out.put("status", challenge.getStatus());
        if (viewerId != null) {
            List<ChallengeAttempt> mine = attemptMapper.listByChallengeAndUser(challenge.getId(), viewerId);
            out.put("attempts", mine.size());
            out.put("myBestScore", mine.stream().mapToInt(ChallengeAttempt::getTotalScore).max().orElse(0));
            out.put("passed", mine.stream().anyMatch(ChallengeAttempt::getPassed));
        }
        return out;
    }

    private List<Map<String, Object>> look(List<Long> ids) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (ids.isEmpty()) return out;
        for (WardrobeItem item : itemMapper.listByIds(ids)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", item.getId());
            row.put("name", item.getName());
            row.put("category", item.getCategory());
            row.put("colorCode", item.getColorCode());
            row.put("imageUrl", item.getImageUrl());
            out.add(row);
        }
        return out;
    }

    private String mask(Object nickname, Object username) {
        String name = nickname == null || String.valueOf(nickname).isBlank()
                ? String.valueOf(username == null ? "" : username) : String.valueOf(nickname);
        if (name.isBlank()) return "***";
        return name.charAt(0) + "*";
    }

    private List<Long> parseIds(String json) {
        if (json == null || json.isBlank()) return List.of();
        try {
            return objectMapper.readValue(json, new TypeReference<>() {
            });
        } catch (Exception ex) {
            return List.of();
        }
    }

    private Map<String, Object> parseObject(String json) {
        if (json == null || json.isBlank()) return new LinkedHashMap<>();
        try {
            return objectMapper.readValue(json, new TypeReference<>() {
            });
        } catch (Exception ex) {
            return new LinkedHashMap<>();
        }
    }

    private String write(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            throw new IllegalStateException("JSON 序列化失败", ex);
        }
    }
}
