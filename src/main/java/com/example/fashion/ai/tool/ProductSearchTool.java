package com.example.fashion.ai.tool;

import com.example.fashion.common.PageResult;
import com.example.fashion.product.domain.Category;
import com.example.fashion.product.domain.Tag;
import com.example.fashion.product.repository.TagMapper;
import com.example.fashion.product.service.ProductService;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * AI 顾问的只读商品检索 Tool。只能查询在售商品，不暴露任何写操作。
 */
@Component
public class ProductSearchTool {

    private final ProductService productService;
    private final TagMapper tagMapper;

    public ProductSearchTool(ProductService productService, TagMapper tagMapper) {
        this.productService = productService;
        this.tagMapper = tagMapper;
    }

    @Tool(name = "search_products", description = "只读工具：从本站真实商品库检索在售商品，返回商品 id、名称、价格、品类、标签、材质(material)和商品描述(description)。"
            + "当用户提到连衣裙、通勤裙、外套、裤子等商品需求，或询问材质/面料/商品详情时必须先调用本工具，禁止凭空编造商品。")
    public Map<String, Object> search(
            @ToolParam(description = "用户原始需求文本，例如：通勤裙、165/52 想买连衣裙") String query,
            @ToolParam(description = "返回商品数量，1-5", required = false) int limit) {
        int size = Math.min(Math.max(limit <= 0 ? 3 : limit, 1), 5);
        String text = query == null ? "" : query.trim();
        String category = detectCategory(text);
        Long styleTagId = detectStyleTagId(text);
        String keyword = cleanKeyword(text);

        PageResult<Map<String, Object>> page = productService.list(
                "ON_SALE", category, null, null, styleTagId, keyword, null, null, null, 1, size);
        String strategy = "keyword";
        if (page.getTotal() == 0 && (keyword != null || category != null || styleTagId != null)) {
            // 实体已识别为品类/风格但商品名不含该词：放宽关键词，仍只查真实在售数据
            page = productService.list("ON_SALE", category, null, null, styleTagId, null,
                    null, null, null, 1, size);
            strategy = "category-only";
        }
        if (page.getTotal() == 0 && styleTagId != null) {
            page = productService.list("ON_SALE", category, null, null, null, null,
                    null, null, null, 1, size);
            strategy = "category-without-style";
        }

        List<Map<String, Object>> products = new ArrayList<>();
        for (Map<String, Object> card : page.getList()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", card.get("id"));
            item.put("name", card.get("name"));
            item.put("subtitle", card.get("subtitle"));
            item.put("material", card.get("material"));
            item.put("description", card.get("description"));
            item.put("price", card.get("price"));
            item.put("category", card.get("category"));
            item.put("categoryName", Category.label(String.valueOf(card.get("category"))));
            item.put("coverUrl", card.get("coverUrl"));
            item.put("tags", card.get("tags"));
            products.add(item);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("products", products);
        result.put("total", page.getTotal());
        result.put("strategy", strategy);
        if (products.isEmpty()) {
            result.put("message", "商品库中没有符合条件的在售商品");
        }
        return result;
    }

    private String detectCategory(String text) {
        if (text.matches(".*(连衣裙|裙子|长裙|半裙|裙).*")) return Category.DRESS.getCode();
        if (text.matches(".*(外套|夹克|风衣|大衣|开衫).*")) return Category.OUTER.getCode();
        if (text.matches(".*(裤|牛仔|西裤|短裤).*")) return Category.BOTTOM.getCode();
        if (text.matches(".*(衬衫|T恤|上衣|针织|毛衣|吊带).*")) return Category.TOP.getCode();
        if (text.matches(".*(鞋|靴).*")) return Category.SHOES.getCode();
        if (text.matches(".*(包|背包|手提).*")) return Category.BAG.getCode();
        if (text.matches(".*(配饰|围巾|帽子|腰带|首饰).*")) return Category.ACCESSORY.getCode();
        return null;
    }

    private Long detectStyleTagId(String text) {
        if (text.isBlank()) return null;
        for (Tag tag : tagMapper.findAll()) {
            if ("STYLE".equals(tag.getType()) && tag.getName() != null && text.contains(tag.getName())) {
                return tag.getId();
            }
        }
        return null;
    }

    private String cleanKeyword(String text) {
        String keyword = text.replaceAll("\\d{2,3}\\s*[/／]\\s*\\d{2,3}", " ")
                .replaceAll("身高|体重|胸围|腰围|臀围|肩宽|厘米|公分|cm|CM|斤|公斤|kg|KG", " ")
                .replaceAll("帮我|推荐|想要|看看|有没有|请问|适合|合适|码|尺码|尺码推荐", " ")
                .replaceAll("[，,。！!？?；;：:、\\s]+", " ")
                .trim();
        return keyword.isEmpty() ? null : keyword;
    }
}
