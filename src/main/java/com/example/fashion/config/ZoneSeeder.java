package com.example.fashion.config;

import com.example.fashion.product.domain.Tag;
import com.example.fashion.product.repository.TagMapper;
import com.example.fashion.zone.domain.StyleZone;
import com.example.fashion.zone.domain.ZoneTagRule;
import com.example.fashion.zone.repository.ZoneMapper;
import com.example.fashion.zone.repository.ZoneTagRuleMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 首发 5 个预设风格分区及其标签映射。
 * 仅在 style_zone 空表时播种；重启不会覆盖管理员后续修改/删除（与配置种子口径一致）。
 */
@Component
@Order(2)
public class ZoneSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(ZoneSeeder.class);

    private final ZoneMapper zoneMapper;
    private final ZoneTagRuleMapper ruleMapper;
    private final TagMapper tagMapper;

    public ZoneSeeder(ZoneMapper zoneMapper, ZoneTagRuleMapper ruleMapper, TagMapper tagMapper) {
        this.zoneMapper = zoneMapper;
        this.ruleMapper = ruleMapper;
        this.tagMapper = tagMapper;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (zoneMapper.countAll() > 0) {
            log.info("zone_seed_skipped reason=zones_exist");
            return;
        }
        Map<String, Long> tagIds = new LinkedHashMap<>();
        for (Tag tag : tagMapper.findAll()) {
            tagIds.put(tag.getCode(), tag.getId());
        }
        if (tagIds.isEmpty()) {
            log.warn("zone_seed_skipped reason=no_tags");
            return;
        }

        zone("极简通勤", "干净线条与中性色，办公室到下班都成立", 10,
                tagIds, List.of(Map.entry("minimal", 100), Map.entry("commute", 90)));
        zone("甜美约会", "柔和色彩与轻盈廓形，见面穿搭不费力", 20,
                tagIds, List.of(Map.entry("sweet", 100), Map.entry("statement", 80)));
        zone("复古学院", "格纹、棕色与学院感层次，耐看又有故事", 30,
                tagIds, List.of(Map.entry("retro", 100)));
        zone("街头中性", "硬挺版型与工装细节，松弛感拉满", 40,
                tagIds, List.of(Map.entry("street", 100)));
        zone("四季基础", "不受季节约束的常青单品，衣橱底盘", 50,
                tagIds, List.of(Map.entry("ALL", 100), Map.entry("minimal", 60)));
        log.info("zone_seed_done count={}", zoneMapper.countAll());
    }

    private void zone(String name, String description, int sortOrder,
                      Map<String, Long> tagIds, List<Map.Entry<String, Integer>> rules) {
        StyleZone zone = new StyleZone();
        zone.setName(name);
        zone.setDescription(description);
        zone.setStatus("ENABLED");
        zone.setSortOrder(sortOrder);
        zoneMapper.insert(zone);
        for (Map.Entry<String, Integer> rule : rules) {
            Long tagId = tagIds.get(rule.getKey());
            if (tagId == null) {
                continue;
            }
            ZoneTagRule saved = new ZoneTagRule();
            saved.setZoneId(zone.getId());
            saved.setTagId(tagId);
            saved.setWeight(rule.getValue());
            ruleMapper.insert(saved);
        }
    }
}
