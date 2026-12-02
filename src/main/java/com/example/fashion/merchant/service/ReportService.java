package com.example.fashion.merchant.service;

import com.example.fashion.common.BizException;
import com.example.fashion.common.UserContext;
import com.example.fashion.merchant.domain.Merchant;
import com.example.fashion.merchant.repository.ReportMapper;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 经营报表：CSV 导出 + 浏览-加购-下单-支付漏斗 */
@Service
public class ReportService {

    private final MerchantService merchantService;
    private final ReportMapper mapper;

    public ReportService(MerchantService merchantService, ReportMapper mapper) {
        this.merchantService = merchantService;
        this.mapper = mapper;
    }

    public Map<String, Object> funnel(int days) {
        Merchant merchant = merchantService.requireMerchant(UserContext.userId());
        int range = days == 30 ? 30 : 7;
        Map<String, Object> row = mapper.funnel(merchant.getId(), range);
        long browse = num(row.get("browseUsers"));
        long cart = num(row.get("cartUsers"));
        long order = num(row.get("orderUsers"));
        long paid = num(row.get("paidUsers"));

        List<Map<String, Object>> steps = new ArrayList<>();
        steps.add(step("浏览商品", browse, 100.0));
        steps.add(step("加入购物车", cart, rate(cart, browse)));
        steps.add(step("提交订单", order, rate(order, browse)));
        steps.add(step("完成支付", paid, rate(paid, browse)));

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("days", range);
        data.put("steps", steps);
        data.put("browseToCart", rate(cart, browse));
        data.put("cartToOrder", rate(order, cart));
        data.put("orderToPaid", rate(paid, order));
        return data;
    }

    private Map<String, Object> step(String name, long count, double fromBrowse) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("name", name);
        item.put("count", count);
        item.put("fromBrowse", Math.round(fromBrowse * 100) / 100.0);
        return item;
    }

    private double rate(long numerator, long denominator) {
        return denominator == 0 ? 0 : Math.round(numerator * 10000.0 / denominator) / 100.0;
    }

    private long num(Object value) {
        return value == null ? 0 : ((Number) value).longValue();
    }

    /** 导出 CSV：UTF-8 BOM + 标准转义，Excel 直接打开不乱码 */
    public byte[] export(String type) {
        Merchant merchant = merchantService.requireMerchant(UserContext.userId());
        List<Map<String, Object>> rows;
        List<String> headers;
        switch (type == null ? "" : type.toLowerCase()) {
            case "products" -> {
                rows = mapper.exportProducts(merchant.getId());
                headers = List.of("id", "name", "category", "price", "status", "sales", "createdAt");
            }
            case "orders" -> {
                rows = mapper.exportOrders(merchant.getId());
                headers = List.of("id", "orderNo", "status", "totalAmount", "receiverName",
                        "expressCompany", "trackingNo", "createdAt");
            }
            case "refunds" -> {
                rows = mapper.exportRefunds(merchant.getId());
                headers = List.of("id", "refundNo", "orderId", "type", "amount", "status", "reason", "createdAt");
            }
            default -> throw new BizException("不支持的报表类型");
        }
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append(String.join(",", headers)).append("\r\n");
        for (Map<String, Object> row : rows) {
            List<String> cells = new ArrayList<>();
            for (String header : headers) {
                Object value = row.get(header);
                cells.add(csv(value == null ? "" : String.valueOf(value)));
            }
            sb.append(String.join(",", cells)).append("\r\n");
        }
        return sb.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    private String csv(String value) {
        String safe = value.replace("\"", "\"\"");
        return "\"" + safe + "\"";
    }
}
