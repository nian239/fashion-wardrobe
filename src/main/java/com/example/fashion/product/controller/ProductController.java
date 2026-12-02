package com.example.fashion.product.controller;

import com.example.fashion.common.PageResult;
import com.example.fashion.common.R;
import com.example.fashion.common.UserContext;
import com.example.fashion.product.domain.Category;
import com.example.fashion.product.domain.Tag;
import com.example.fashion.product.repository.TagMapper;
import com.example.fashion.product.service.ProductService;
import com.example.fashion.recommend.service.RecommendService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Arrays;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/products")
public class ProductController {

    private final ProductService productService;
    private final RecommendService recommendService;
    private final TagMapper tagMapper;

    public ProductController(ProductService productService, RecommendService recommendService, TagMapper tagMapper) {
        this.productService = productService;
        this.recommendService = recommendService;
        this.tagMapper = tagMapper;
    }

    @GetMapping
    public R<PageResult<Map<String, Object>>> list(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) Long styleTagId,
            @RequestParam(required = false) String colorCode,
            @RequestParam(required = false) String season,
            @RequestParam(required = false) String sizeLabel,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) BigDecimal minPrice,
            @RequestParam(required = false) BigDecimal maxPrice,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "12") int size) {
        return R.ok(productService.list("ON_SALE", category, colorCode, season, styleTagId, sizeLabel,
                keyword, minPrice, maxPrice, null, page, size));
    }

    /** 搜索联想词：游客可用 */
    @GetMapping("/suggest")
    public R<java.util.List<String>> suggest(@RequestParam(required = false) String q) {
        return R.ok(productService.suggest(q));
    }

    @GetMapping("/meta")
    public R<Map<String, Object>> meta() {
        List<Tag> tags = tagMapper.findAll();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("tags", tags);
        data.put("styleTags", tags.stream().filter(t -> "STYLE".equals(t.getType())).toList());
        data.put("colorTags", tags.stream().filter(t -> "COLOR".equals(t.getType())).toList());
        data.put("seasonTags", tags.stream().filter(t -> "SEASON".equals(t.getType())).toList());
        // TR-2：品类字典由后端 Category 枚举动态生成，前端展示优先走这里
        data.put("categories", Arrays.stream(Category.values())
                .map(c -> Map.of("code", c.getCode(), "name", c.getName()))
                .toList());
        return R.ok(data);
    }

    @GetMapping("/{id}")
    public R<Map<String, Object>> detail(@PathVariable Long id) {
        // 商家与管理员可查看未上架商品（用于后台预览）
        String role = UserContext.role();
        boolean privileged = "ADMIN".equals(role) || "MERCHANT".equals(role);
        return R.ok(productService.detail(id, privileged));
    }

    @GetMapping("/{id}/size-recommend")
    public R<Map<String, Object>> sizeRecommend(@PathVariable Long id) {
        return R.ok(recommendService.recommend(id));
    }
}
