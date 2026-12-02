package com.example.fashion.merchant.service;

import com.example.fashion.common.UserContext;
import com.example.fashion.merchant.domain.Merchant;
import com.example.fashion.merchant.repository.MerchantStatsMapper;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** FR-8 经营趋势：近 7/30 日销售额、订单数与商品销量排行（纯本地聚合） */
@Service
public class MerchantStatsService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MM-dd");
    private final MerchantService merchantService;
    private final MerchantStatsMapper statsMapper;

    public MerchantStatsService(MerchantService merchantService, MerchantStatsMapper statsMapper) {
        this.merchantService = merchantService;
        this.statsMapper = statsMapper;
    }

    public Map<String, Object> trend(int days) {
        Merchant merchant = merchantService.requireMerchant(UserContext.userId());
        int range = days == 30 ? 30 : 7;
        List<Map<String, Object>> rows = statsMapper.trend(merchant.getId(), range);
        Map<String, Map<String, Object>> byDay = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) byDay.put(String.valueOf(row.get("date")), row);

        List<Map<String, Object>> points = new ArrayList<>();
        BigDecimal totalSales = BigDecimal.ZERO;
        long totalOrders = 0;
        for (int i = range - 1; i >= 0; i--) {
            String label = LocalDate.now().minusDays(i).format(DAY);
            Map<String, Object> row = byDay.get(label);
            BigDecimal sales = row == null ? BigDecimal.ZERO : (BigDecimal) row.get("sales");
            long orders = row == null ? 0 : ((Number) row.get("orders")).longValue();
            totalSales = totalSales.add(sales);
            totalOrders += orders;
            Map<String, Object> point = new LinkedHashMap<>();
            point.put("date", label);
            point.put("sales", sales);
            point.put("orders", orders);
            points.add(point);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("days", range);
        data.put("points", points);
        data.put("summary", Map.of("totalSales", totalSales, "totalOrders", totalOrders));
        return data;
    }

    public Map<String, Object> topProducts(int days, int limit) {
        Merchant merchant = merchantService.requireMerchant(UserContext.userId());
        int range = days == 30 ? 30 : 7;
        int size = Math.max(1, Math.min(limit, 20));
        List<Map<String, Object>> rows = statsMapper.topProducts(merchant.getId(), range, size);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("days", range);
        data.put("list", rows);
        return data;
    }
}
