package com.example.fashion.zone.service;

import com.example.fashion.common.BizException;
import com.example.fashion.common.PageResult;
import com.example.fashion.notification.domain.NotificationEvent;
import com.example.fashion.notification.service.NotificationService;
import com.example.fashion.product.domain.Product;
import com.example.fashion.product.domain.ProductTagRow;
import com.example.fashion.product.domain.Tag;
import com.example.fashion.product.repository.TagMapper;
import com.example.fashion.zone.domain.StyleZone;
import com.example.fashion.zone.domain.ZoneTagRule;
import com.example.fashion.zone.repository.ZoneFollowMapper;
import com.example.fashion.zone.repository.ZoneMapper;
import com.example.fashion.zone.repository.ZoneProductMapper;
import com.example.fashion.zone.repository.ZoneTagRuleMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.example.fashion.common.PageParams;

/**
 * 风格分区（B9）：分区 = 标签的上层分组。
 * 分区商品/上新/关注全部由管理员维护的 zone_tag_rule 驱动，商品表与商家上架流程零改动。
 */
@Service
    public class ZoneService {

    private static final Logger log = LoggerFactory.getLogger(ZoneService.class);

    private final ZoneMapper zoneMapper;
    private final ZoneTagRuleMapper ruleMapper;
    private final ZoneProductMapper zoneProductMapper;
    private final ZoneFollowMapper followMapper;
    private final TagMapper tagMapper;
    private final NotificationService notificationService;

    public ZoneService(ZoneMapper zoneMapper, ZoneTagRuleMapper ruleMapper, ZoneProductMapper zoneProductMapper,
                       ZoneFollowMapper followMapper, TagMapper tagMapper, NotificationService notificationService) {
        this.zoneMapper = zoneMapper;
        this.ruleMapper = ruleMapper;
        this.zoneProductMapper = zoneProductMapper;
        this.followMapper = followMapper;
        this.tagMapper = tagMapper;
        this.notificationService = notificationService;
    }

    /* ---------------- 查询 ---------------- */

    /** includeDisabled=true 供 ADMIN 后台使用；用户侧只看到启用分区 */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> list(boolean includeDisabled, Long userId) {
        List<StyleZone> zones = includeDisabled ? zoneMapper.findAll() : zoneMapper.findEnabled();
        // 标签名只查一次，避免每个分区重复全表扫描
        Map<Long, String> tagNames = allTagNames();
        return zones.stream().map(z -> view(z, userId, tagNames)).toList();
    }

    @Transactional(readOnly = true)
    public Map<String, Object> detail(Long id, Long userId, boolean admin) {
        return view(requireZone(id, admin), userId);
    }

    @Transactional(readOnly = true)
    public PageResult<Map<String, Object>> products(Long id, int page, int size) {
        return page(id, page, size, false);
    }

    @Transactional(readOnly = true)
    public PageResult<Map<String, Object>> newArrivals(Long id, int page, int size) {
        return page(id, page, size, true);
    }

    private PageResult<Map<String, Object>> page(Long id, int page, int size, boolean arrivals) {
        requireZone(id, false);
        int p = PageParams.page(page);
        int s = Math.min(Math.max(size, 1), 60);
        long total = zoneProductMapper.countProducts(id);
        List<Product> products = arrivals
                ? zoneProductMapper.pageNewArrivals(id, s, PageParams.offset(p, s))
                : zoneProductMapper.pageProducts(id, s, PageParams.offset(p, s));
        return new PageResult<>(cards(products), total, p, s);
    }

    /* ---------------- 关注 ---------------- */

    @Transactional
    public boolean follow(Long userId, Long zoneId) {
        StyleZone zone = requireZone(zoneId, false);
        if (followMapper.follow(userId, zoneId) == 0) {
            return false;
        }
        Map<String, String> params = new LinkedHashMap<>();
        params.put("zoneId", String.valueOf(zoneId));
        params.put("zoneName", zone.getName());
        notificationService.notify(userId, NotificationEvent.ZONE_FOLLOWED, params, zoneId);
        return true;
    }

    public boolean unfollow(Long userId, Long zoneId) {
        requireZone(zoneId, false);
        return followMapper.unfollow(userId, zoneId) > 0;
    }

    /* ---------------- ADMIN 维护 ---------------- */

    @Transactional
    public Map<String, Object> create(String name, String description, Integer sortOrder) {
        String cleanName = validateName(name);
        StyleZone zone = new StyleZone();
        zone.setName(cleanName);
        zone.setDescription(description == null || description.isBlank() ? null : description.trim());
        zone.setStatus("ENABLED");
        zone.setSortOrder(sortOrder == null ? 0 : sortOrder);
        try {
            zoneMapper.insert(zone);
        } catch (DuplicateKeyException ex) {
            throw BizException.conflict("分区名称已存在");
        }
        log.info("zone_created id={} name={}", zone.getId(), cleanName);
        return view(zone, null);
    }

    @Transactional
    public Map<String, Object> update(Long id, String name, String description, Integer sortOrder) {
        requireZone(id, true);
        StyleZone zone = new StyleZone();
        zone.setId(id);
        zone.setName(validateName(name));
        zone.setDescription(description == null || description.isBlank() ? null : description.trim());
        zone.setSortOrder(sortOrder == null ? 0 : sortOrder);
        try {
            zoneMapper.update(zone);
        } catch (DuplicateKeyException ex) {
            throw BizException.conflict("分区名称已存在");
        }
        return view(requireZone(id, true), null);
    }

    @Transactional
    public boolean changeStatus(Long id, String status) {
        requireZone(id, true);
        String st = status == null ? "" : status.trim().toUpperCase();
        if (!"ENABLED".equals(st) && !"DISABLED".equals(st)) {
            throw new BizException("分区状态只能是 ENABLED / DISABLED");
        }
        return zoneMapper.updateStatus(id, st) > 0;
    }

    @Transactional
    public boolean delete(Long id) {
        requireZone(id, true);
        zoneMapper.delete(id);
        ruleMapper.deleteByZoneId(id);
        followMapper.deleteByZoneId(id);
        return true;
    }

    /** 全量替换分区↔标签映射；标签必须存在，权重缺省 100 */
    @Transactional
    public List<Map<String, Object>> configureTags(Long id, List<ZoneTagRule> rules) {
        requireZone(id, true);
        ruleMapper.deleteByZoneId(id);
        if (rules != null) {
            for (ZoneTagRule rule : rules) {
                if (rule == null || rule.getTagId() == null) {
                    throw new BizException("标签ID不能为空");
                }
                if (tagMapper.findById(rule.getTagId()) == null) {
                    throw BizException.notFound("标签不存在");
                }
                ZoneTagRule saved = new ZoneTagRule();
                saved.setZoneId(id);
                saved.setTagId(rule.getTagId());
                saved.setWeight(rule.getWeight() == null ? 100 : rule.getWeight());
                ruleMapper.insert(saved);
            }
        }
        log.info("zone_tags_configured zoneId={} count={}", id, ruleMapper.countByZoneId(id));
        Map<String, Object> result = view(requireZone(id, true), null);
        Object tags = result.get("tags");
        return tags == null ? List.of() : castTags(tags);
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> castTags(Object tags) {
        return (List<Map<String, Object>>) tags;
    }

    /* ---------------- 内部工具 ---------------- */

    private StyleZone requireZone(Long id, boolean admin) {
        if (id == null) {
            throw BizException.notFound("分区不存在");
        }
        StyleZone zone = zoneMapper.findById(id);
        if (zone == null || (!admin && !"ENABLED".equals(zone.getStatus()))) {
            throw BizException.notFound("分区不存在");
        }
        return zone;
    }

    private String validateName(String name) {
        String clean = name == null ? "" : name.trim();
        if (clean.isEmpty() || clean.length() > 60) {
            throw new BizException("分区名称长度为 1-60 个字符");
        }
        return clean;
    }

    private Map<String, Object> view(StyleZone zone, Long userId) {
        return view(zone, userId, allTagNames());
    }

    /** 一次性取全部标签名，避免每个分区都全表扫描一次 */
    private Map<Long, String> allTagNames() {
        Map<Long, String> tagNames = new LinkedHashMap<>();
        for (Tag tag : tagMapper.findAll()) {
            tagNames.put(tag.getId(), tag.getName());
        }
        return tagNames;
    }

    private Map<String, Object> view(StyleZone zone, Long userId, Map<Long, String> tagNames) {
        List<Map<String, Object>> tags = new ArrayList<>();
        for (ZoneTagRule rule : ruleMapper.findByZoneId(zone.getId())) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("tagId", rule.getTagId());
            item.put("tagName", tagNames.get(rule.getTagId()));
            item.put("weight", rule.getWeight());
            tags.add(item);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", zone.getId());
        out.put("name", zone.getName());
        out.put("description", zone.getDescription());
        out.put("status", zone.getStatus());
        out.put("sortOrder", zone.getSortOrder());
        out.put("createdAt", zone.getCreatedAt());
        out.put("tags", tags);
        if (userId != null) {
            out.put("followed", followMapper.isFollowing(userId, zone.getId()) > 0);
        }
        return out;
    }

    private List<Map<String, Object>> cards(List<Product> products) {
        Map<Long, List<Tag>> tagMap = new LinkedHashMap<>();
        if (!products.isEmpty()) {
            List<Long> ids = products.stream().map(Product::getId).toList();
            for (ProductTagRow row : tagMapper.findByProductIds(ids)) {
                Tag tag = new Tag();
                tag.setId(row.getId());
                tag.setType(row.getType());
                tag.setName(row.getName());
                tag.setCode(row.getCode());
                tag.setSortNo(row.getSortNo() == null ? 0 : row.getSortNo());
                tagMap.computeIfAbsent(row.getProductId(), k -> new ArrayList<>()).add(tag);
            }
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Product p : products) {
            Map<String, Object> card = new LinkedHashMap<>();
            card.put("id", p.getId());
            card.put("name", p.getName());
            card.put("subtitle", p.getSubtitle());
            card.put("price", p.getPrice());
            card.put("category", p.getCategory());
            card.put("colorCode", p.getColorCode());
            card.put("season", p.getSeason());
            card.put("status", p.getStatus());
            card.put("coverUrl", p.getCoverUrl());
            card.put("sales", p.getSales());
            card.put("createdAt", p.getCreatedAt());
            card.put("tags", tagMap.getOrDefault(p.getId(), List.of()));
            out.add(card);
        }
        return out;
    }
}
