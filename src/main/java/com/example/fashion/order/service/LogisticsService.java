package com.example.fashion.order.service;

import com.example.fashion.common.BizException;
import com.example.fashion.common.UserContext;
import com.example.fashion.merchant.domain.Merchant;
import com.example.fashion.merchant.service.MerchantService;
import com.example.fashion.order.domain.Order;
import com.example.fashion.order.repository.LogisticsTraceMapper;
import com.example.fashion.order.repository.OrderMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** 物流轨迹：商家补录节点，买家按订单查看时间线（不接外部物流 API） */
@Service
public class LogisticsService {

    private final LogisticsTraceMapper traceMapper;
    private final OrderMapper orderMapper;
    private final MerchantService merchantService;

    public LogisticsService(LogisticsTraceMapper traceMapper, OrderMapper orderMapper,
                            MerchantService merchantService) {
        this.traceMapper = traceMapper;
        this.orderMapper = orderMapper;
        this.merchantService = merchantService;
    }

    public record TraceReq(String traceTime, String location, String description) {
    }

    /** 买家查看：只允许订单本人 */
    public List<Map<String, Object>> buyerTraces(Long userId, Long orderId) {
        Order order = orderMapper.findById(orderId);
        if (order == null) throw BizException.notFound("订单不存在");
        if (!userId.equals(order.getUserId())) throw BizException.forbidden("无权查看该订单物流");
        return traceMapper.findByOrder(orderId);
    }

    /** 商家补录：只允许本商家订单 */
    @Transactional
    public Map<String, Object> merchantAdd(Long merchantUserId, Long orderId, TraceReq req) {
        Merchant merchant = merchantService.requireMerchant(merchantUserId);
        Order order = orderMapper.findById(orderId);
        if (order == null) throw BizException.notFound("订单不存在");
        if (!merchant.getId().equals(order.getMerchantId())) throw BizException.forbidden("无权操作其他商家的订单");
        if (req == null || req.description() == null || req.description().isBlank()) {
            throw new BizException("请填写轨迹描述");
        }
        if (req.description().length() > 255) throw new BizException("轨迹描述不超过 255 字符");
        LocalDateTime time = req.traceTime() == null || req.traceTime().isBlank()
                ? LocalDateTime.now() : LocalDateTime.parse(req.traceTime());
        traceMapper.insert(orderId, merchant.getId(), time,
                req.location() == null ? null : req.location().trim(),
                req.description().trim(), merchantUserId);
        return Map.of("created", 1);
    }

    public List<Map<String, Object>> merchantTraces(Long merchantUserId, Long orderId) {
        Merchant merchant = merchantService.requireMerchant(merchantUserId);
        Order order = orderMapper.findById(orderId);
        if (order == null) throw BizException.notFound("订单不存在");
        if (!merchant.getId().equals(order.getMerchantId())) throw BizException.forbidden("无权操作其他商家的订单");
        return traceMapper.findByOrder(orderId);
    }
}
