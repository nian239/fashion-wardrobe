package com.example.fashion.vote.service;

import com.example.fashion.common.BizException;
import com.example.fashion.common.UserContext;
import com.example.fashion.notification.domain.NotificationEvent;
import com.example.fashion.notification.service.NotificationService;
import com.example.fashion.product.domain.Product;
import com.example.fashion.product.repository.ProductMapper;
import com.example.fashion.user.domain.User;
import com.example.fashion.user.repository.UserMapper;
import com.example.fashion.vote.domain.BallotView;
import com.example.fashion.vote.domain.HelpVote;
import com.example.fashion.vote.domain.HelpVoteBallot;
import com.example.fashion.vote.domain.HelpVoteOption;
import com.example.fashion.vote.domain.OptionInput;
import com.example.fashion.vote.repository.HelpVoteBallotMapper;
import com.example.fashion.vote.repository.HelpVoteMapper;
import com.example.fashion.vote.repository.HelpVoteOptionMapper;
import com.example.fashion.wardrobe.domain.WardrobeItem;
import com.example.fashion.wardrobe.repository.WardrobeItemMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 帮我选投票（B5）：USER 权限，投票只做展示排序不进榜。
 * 防刷口径：创建投票 24h 限流（参照 RESTOCK_ALERT），同一用户对同一投票唯一一票（DB 唯一键 + 前置校验）。
 */
@Service
public class VoteService {

    private static final Logger log = LoggerFactory.getLogger(VoteService.class);
    private static final int MAX_OPTIONS = 3;

    private final HelpVoteMapper voteMapper;
    private final HelpVoteOptionMapper optionMapper;
    private final HelpVoteBallotMapper ballotMapper;
    private final ProductMapper productMapper;
    private final WardrobeItemMapper itemMapper;
    private final UserMapper userMapper;
    private final NotificationService notificationService;

    public VoteService(HelpVoteMapper voteMapper, HelpVoteOptionMapper optionMapper, HelpVoteBallotMapper ballotMapper,
                       ProductMapper productMapper, WardrobeItemMapper itemMapper, UserMapper userMapper,
                       NotificationService notificationService) {
        this.voteMapper = voteMapper;
        this.optionMapper = optionMapper;
        this.ballotMapper = ballotMapper;
        this.productMapper = productMapper;
        this.itemMapper = itemMapper;
        this.userMapper = userMapper;
        this.notificationService = notificationService;
    }

    /* ---------------- 创建 / 查询 ---------------- */

    @Transactional
    public Map<String, Object> create(Long userId, String title, String question, List<OptionInput> options) {
        String cleanTitle = required(title, "投票标题", 100);
        String cleanQuestion = required(question, "投票问题", 500);
        if (options == null || options.size() < 2 || options.size() > MAX_OPTIONS) {
            throw new BizException("每个投票需要 2-3 个选项");
        }
        if (voteMapper.countRecentByUser(userId) > 0) {
            throw BizException.conflict("24 小时内只能发起一次帮我选投票");
        }

        List<ResolvedOption> resolved = resolveOptions(userId, options);
        HelpVote vote = new HelpVote();
        vote.setUserId(userId);
        vote.setTitle(cleanTitle);
        vote.setQuestion(cleanQuestion);
        vote.setStatus("OPEN");
        voteMapper.insert(vote);

        for (int i = 0; i < resolved.size(); i++) {
            ResolvedOption source = resolved.get(i);
            HelpVoteOption option = new HelpVoteOption();
            option.setVoteId(vote.getId());
            option.setSourceType(source.sourceType());
            option.setSourceId(source.sourceId());
            option.setOptionLabel(source.label());
            option.setSortOrder(i + 1);
            optionMapper.insert(option);
        }

        Map<String, String> params = new LinkedHashMap<>();
        params.put("voteId", String.valueOf(vote.getId()));
        params.put("title", cleanTitle);
        notificationService.notify(userId, NotificationEvent.HELP_VOTE_CREATED, params, vote.getId());
        log.info("help_vote_created id={} userId={} options={}", vote.getId(), userId, resolved.size());
        return detail(vote.getId(), userId);
    }

    public List<Map<String, Object>> mine(Long userId) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (HelpVote vote : voteMapper.findByUser(userId)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", vote.getId());
            row.put("title", vote.getTitle());
            row.put("status", vote.getStatus());
            row.put("createdAt", vote.getCreatedAt());
            out.add(row);
        }
        return out;
    }

    public Map<String, Object> detail(Long voteId, Long viewerId) {
        HelpVote vote = requireVote(voteId);
        List<HelpVoteOption> options = optionMapper.findByVoteId(voteId);
        HelpVoteBallot mine = viewerId == null ? null : ballotMapper.findByVoteAndUser(voteId, viewerId);

        List<Map<String, Object>> optionViews = new ArrayList<>();
        for (HelpVoteOption option : options) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", option.getId());
            row.put("sourceType", option.getSourceType());
            row.put("sourceId", option.getSourceId());
            row.put("optionLabel", option.getOptionLabel());
            row.put("voteCount", ballotMapper.countByOptionId(option.getId()));
            optionViews.add(row);
        }

        List<Map<String, Object>> ballots = new ArrayList<>();
        for (BallotView view : ballotMapper.listByVoteId(voteId)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("optionId", view.getOptionId());
            row.put("userId", view.getUserId());
            row.put("voterName", view.getVoterName());
            row.put("comment", view.getComment());
            row.put("createdAt", view.getCreatedAt());
            ballots.add(row);
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", vote.getId());
        out.put("title", vote.getTitle());
        out.put("question", vote.getQuestion());
        out.put("status", vote.getStatus());
        out.put("creatorId", vote.getUserId());
        out.put("createdAt", vote.getCreatedAt());
        out.put("mine", viewerId != null && viewerId.equals(vote.getUserId()));
        out.put("myOptionId", mine == null ? null : mine.getOptionId());
        out.put("canBallot", "OPEN".equals(vote.getStatus()) && mine == null);
        out.put("options", optionViews);
        out.put("ballots", ballots);
        out.put("totalBallots", ballots.size());
        return out;
    }

    /* ---------------- 投票 / 关闭 ---------------- */

    @Transactional
    public Map<String, Object> ballot(Long userId, Long voteId, Long optionId, String comment) {
        HelpVote vote = requireVote(voteId);
        if (!"OPEN".equals(vote.getStatus())) {
            throw BizException.conflict("投票已关闭");
        }
        HelpVoteOption option = optionMapper.findById(optionId);
        if (option == null || !option.getVoteId().equals(voteId)) {
            throw BizException.notFound("选项不存在");
        }
        if (ballotMapper.findByVoteAndUser(voteId, userId) != null) {
            throw BizException.conflict("同一投票只能投一次");
        }

        HelpVoteBallot ballot = new HelpVoteBallot();
        ballot.setVoteId(voteId);
        ballot.setOptionId(optionId);
        ballot.setUserId(userId);
        String text = comment == null ? null : comment.trim();
        if (text != null && text.length() > 500) {
            throw new BizException("建议文字最多 500 字");
        }
        ballot.setComment(text == null || text.isEmpty() ? null : text);
        try {
            ballotMapper.insert(ballot);
        } catch (DuplicateKeyException ex) {
            throw BizException.conflict("同一投票只能投一次");
        }

        if (!vote.getUserId().equals(userId)) {
            Map<String, String> params = new LinkedHashMap<>();
            params.put("voteId", String.valueOf(voteId));
            params.put("title", vote.getTitle());
            params.put("voterName", displayName(userId));
            params.put("comment", ballot.getComment() == null ? "未附文字" : ballot.getComment());
            notificationService.notify(vote.getUserId(), NotificationEvent.HELP_VOTE_BALLOT, params, voteId);
        }
        log.info("help_vote_ballot voteId={} optionId={} userId={}", voteId, optionId, userId);
        return detail(voteId, userId);
    }

    @Transactional
    public boolean close(Long userId, Long voteId) {
        HelpVote vote = requireVote(voteId);
        if (!vote.getUserId().equals(userId)) {
            throw BizException.forbidden("只有创建者可以关闭投票");
        }
        if (!"OPEN".equals(vote.getStatus())) {
            throw BizException.conflict("投票已关闭");
        }
        if (voteMapper.close(voteId, "CLOSED") == 0) {
            throw BizException.conflict("投票状态已变更，请刷新后重试");
        }
        return true;
    }

    /* ---------------- 内部工具 ---------------- */

    private HelpVote requireVote(Long voteId) {
        HelpVote vote = voteMapper.findById(voteId);
        if (vote == null) {
            throw BizException.notFound("投票不存在");
        }
        return vote;
    }

    private String required(String value, String label, int max) {
        String clean = value == null ? "" : value.trim();
        if (clean.isEmpty() || clean.length() > max) {
            throw new BizException(label + "长度为 1-" + max + " 个字符");
        }
        return clean;
    }

    private String displayName(Long userId) {
        User user = userMapper.findById(userId);
        if (user == null) {
            return "一位用户";
        }
        return user.getNickname() == null || user.getNickname().isBlank()
                ? user.getUsername() : user.getNickname();
    }

    private List<ResolvedOption> resolveOptions(Long userId, List<OptionInput> options) {
        Set<String> seen = new HashSet<>();
        List<ResolvedOption> out = new ArrayList<>();

        // 批量装配：先按来源分组，一次 IN 查询拿到全部实体（消除 N+1）
        Map<Long, Product> productMap = new HashMap<>();
        Map<Long, WardrobeItem> itemMap = new HashMap<>();
        List<Long> productIds = new ArrayList<>();
        List<Long> itemIds = new ArrayList<>();
        for (OptionInput input : options) {
            if (input == null || input.sourceId() == null) {
                throw new BizException("选项来源不能为空");
            }
            String type = input.sourceType() == null ? "" : input.sourceType().trim().toUpperCase();
            if ("PRODUCT".equals(type)) {
                productIds.add(input.sourceId());
            } else if ("WARDROBE_ITEM".equals(type)) {
                itemIds.add(input.sourceId());
            }
        }
        if (!productIds.isEmpty()) {
            for (Product product : productMapper.findByIds(productIds)) {
                productMap.put(product.getId(), product);
            }
        }
        if (!itemIds.isEmpty()) {
            for (WardrobeItem item : itemMapper.listByIds(itemIds)) {
                itemMap.put(item.getId(), item);
            }
        }

        for (OptionInput input : options) {
            if (input == null || input.sourceId() == null) {
                throw new BizException("选项来源不能为空");
            }
            String type = input.sourceType() == null ? "" : input.sourceType().trim().toUpperCase();
            String defaultLabel;
            if ("PRODUCT".equals(type)) {
                Product product = productMap.get(input.sourceId());
                if (product == null) {
                    throw BizException.notFound("商品不存在");
                }
                defaultLabel = product.getName();
            } else if ("WARDROBE_ITEM".equals(type)) {
                WardrobeItem item = itemMap.get(input.sourceId());
                if (item == null) {
                    throw BizException.notFound("衣橱衣物不存在");
                }
                if (!UserContext.OWNER_USER.equals(item.getOwnerType())
                        || !String.valueOf(userId).equals(item.getOwnerId())) {
                    throw BizException.forbidden("只能用自己的衣橱衣物发起投票");
                }
                defaultLabel = item.getName();
            } else {
                throw new BizException("选项来源只能是 PRODUCT 或 WARDROBE_ITEM");
            }
            if (!seen.add(type + ":" + input.sourceId())) {
                throw new BizException("选项不能重复");
            }
            String label = input.optionLabel() == null || input.optionLabel().isBlank()
                    ? defaultLabel : input.optionLabel().trim();
            if (label.isEmpty() || label.length() > 120) {
                throw new BizException("选项文案长度为 1-120 个字符");
            }
            out.add(new ResolvedOption(type, input.sourceId(), label));
        }
        return out;
    }

    private record ResolvedOption(String sourceType, Long sourceId, String label) {
    }
}
