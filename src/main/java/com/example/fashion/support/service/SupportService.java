package com.example.fashion.support.service;

import com.example.fashion.common.BizException;
import com.example.fashion.common.UserContext;
import com.example.fashion.merchant.domain.Merchant;
import com.example.fashion.merchant.repository.MerchantMapper;
import com.example.fashion.merchant.service.MerchantService;
import com.example.fashion.product.domain.Product;
import com.example.fashion.product.repository.ProductMapper;
import com.example.fashion.support.repository.SupportMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/** 商品问答（问大家）+ 客服工单：本地闭环，不接三方 IM */
@Service
public class SupportService {

    private static final AtomicLong TICKET_SEQ = new AtomicLong();
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final SupportMapper mapper;
    private final ProductMapper productMapper;
    private final MerchantService merchantService;
    private final MerchantMapper merchantMapper;

    public SupportService(SupportMapper mapper, ProductMapper productMapper, MerchantService merchantService,
                          MerchantMapper merchantMapper) {
        this.mapper = mapper;
        this.productMapper = productMapper;
        this.merchantService = merchantService;
        this.merchantMapper = merchantMapper;
    }

    public record QuestionReq(String question) {
    }

    public record AnswerReq(String content) {
    }

    public record TicketReq(Long merchantId, String subject, String content) {
    }

    public record TicketReplyReq(String content) {
    }

    /* ---------- 问大家 ---------- */

    public List<Map<String, Object>> productQuestions(Long productId) {
        return mapper.questionsByProduct(productId);
    }

    /** 买家提问：商品必须在售 */
    @Transactional
    public Map<String, Object> ask(Long userId, Long productId, QuestionReq req) {
        Product product = productMapper.findById(productId);
        if (product == null || !"ON_SALE".equals(product.getStatus())) {
            throw BizException.notFound("商品不存在或已下架");
        }
        if (req == null || req.question() == null || req.question().isBlank()) {
            throw new BizException("请填写问题内容");
        }
        if (req.question().length() > 300) throw new BizException("问题不超过 300 字");
        mapper.insertQuestion(productId, userId, product.getMerchantId(), req.question().trim());
        return Map.of("created", 1);
    }

    /** 商家回答：校验问题归属，重复回答由唯一键拦截 */
    @Transactional
    public Map<String, Object> answer(Long merchantUserId, Long questionId, AnswerReq req) {
        Merchant merchant = merchantService.requireMerchant(merchantUserId);
        if (req == null || req.content() == null || req.content().isBlank()) {
            throw new BizException("请填写回答内容");
        }
        if (req.content().length() > 500) throw new BizException("回答不超过 500 字");
        List<Map<String, Object>> mine = mapper.questionsByMerchant(merchant.getId());
        boolean owned = mine.stream().anyMatch(q -> questionId.equals(((Number) q.get("id")).longValue()));
        if (!owned) throw BizException.forbidden("无权回答该问题");
        try {
            mapper.insertAnswer(questionId, merchant.getId(), req.content().trim());
        } catch (org.springframework.dao.DuplicateKeyException e) {
            throw BizException.conflict("该问题已回答");
        }
        mapper.markAnswered(questionId, merchant.getId());
        return Map.of("created", 1);
    }

    public List<Map<String, Object>> merchantQuestions(Long merchantUserId) {
        Merchant merchant = merchantService.requireMerchant(merchantUserId);
        return mapper.questionsByMerchant(merchant.getId());
    }

    /* ---------- 客服工单 ---------- */

    @Transactional
    public Map<String, Object> createTicket(Long userId, TicketReq req) {
        if (req == null || req.subject() == null || req.subject().isBlank()
                || req.content() == null || req.content().isBlank()) {
            throw new BizException("请填写主题和内容");
        }
        if (req.subject().length() > 120) throw new BizException("主题不超过 120 字");
        if (req.content().length() > 1000) throw new BizException("内容不超过 1000 字");
        String no = "T" + LocalDateTime.now().format(TS) + String.format("%04d", TICKET_SEQ.incrementAndGet() % 10000);
        mapper.insertTicket(no, userId, req.merchantId(), req.subject().trim(), req.content().trim());
        return Map.of("created", 1, "ticketNo", no);
    }

    public List<Map<String, Object>> myTickets(Long userId) {
        return mapper.ticketsByUser(userId);
    }

    public List<Map<String, Object>> merchantTickets(Long merchantUserId, String status) {
        Merchant merchant = merchantService.requireMerchant(merchantUserId);
        return mapper.ticketsByMerchant(merchant.getId(), status);
    }

    /** 工单详情：买家本人、所属商家、管理员可读 */
    public Map<String, Object> ticketDetail(Long userId, String role, Long ticketId) {
        Map<String, Object> ticket = mapper.ticketById(ticketId);
        if (ticket == null) throw BizException.notFound("工单不存在");
        boolean owner = userId.equals(ticket.get("userId"));
        Merchant merchant = merchantMapper.findByUserId(userId);
        boolean merchantOwner = "MERCHANT".equals(role) && merchant != null
                && ticket.get("merchantId") != null
                && merchant.getId().equals(((Number) ticket.get("merchantId")).longValue());
        if (!owner && !merchantOwner && !"ADMIN".equals(role)) throw BizException.forbidden("无权查看该工单");
        Map<String, Object> data = new LinkedHashMap<>(ticket);
        data.put("replies", mapper.replies(ticketId));
        return data;
    }

    @Transactional
    public Map<String, Object> reply(Long userId, String role, Long ticketId, TicketReplyReq req) {
        if (req == null || req.content() == null || req.content().isBlank()) {
            throw new BizException("请填写回复内容");
        }
        if (req.content().length() > 1000) throw new BizException("回复不超过 1000 字");
        ticketDetail(userId, role, ticketId); // 复用归属校验
        String normalizedRole = role == null ? "USER" : role;
        mapper.insertReply(ticketId, userId, normalizedRole, req.content().trim());
        mapper.markReplied(ticketId);
        return Map.of("created", 1);
    }

    @Transactional
    public Map<String, Object> close(Long userId, String role, Long ticketId) {
        ticketDetail(userId, role, ticketId);
        return Map.of("changed", mapper.updateTicketStatus(ticketId, "CLOSED"));
    }
}
