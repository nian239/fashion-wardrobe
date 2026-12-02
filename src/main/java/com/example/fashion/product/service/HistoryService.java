package com.example.fashion.product.service;

import com.example.fashion.common.BizException;
import com.example.fashion.product.domain.Product;
import com.example.fashion.product.repository.BrowseHistoryMapper;
import com.example.fashion.product.repository.ProductMapper;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** P1-3 浏览足迹：登录 USER 的私人浏览记录，服务端按 userId 强制隔离 */
@Service
public class HistoryService {

    private final BrowseHistoryMapper historyMapper;
    private final ProductMapper productMapper;

    public HistoryService(BrowseHistoryMapper historyMapper, ProductMapper productMapper) {
        this.historyMapper = historyMapper;
        this.productMapper = productMapper;
    }

    public Map<String, Object> record(Long userId, Long productId) {
        Product product = productMapper.findById(productId);
        if (product == null || !"ON_SALE".equals(product.getStatus())) {
            throw BizException.notFound("商品不存在或已下架");
        }
        historyMapper.upsert(userId, productId);
        historyMapper.trimOld(userId);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("productId", productId);
        return data;
    }

    public Map<String, Object> list(Long userId) {
        List<Map<String, Object>> rows = historyMapper.list(userId);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("list", rows);
        data.put("total", rows.size());
        return data;
    }

    public void deleteOne(Long userId, Long productId) {
        historyMapper.deleteOne(userId, productId);
    }

    public void clear(Long userId) {
        historyMapper.clear(userId);
    }
}
