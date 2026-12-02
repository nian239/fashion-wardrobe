package com.example.fashion.user.service;

import com.example.fashion.common.BizException;
import com.example.fashion.user.domain.BodyProfile;
import com.example.fashion.user.repository.BodyProfileMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 身材档案：只有本人可读写（接口层用登录态 userId 定位，不接受请求体传入 userId）。
 */
@Service
public class BodyProfileService {

    private final BodyProfileMapper bodyProfileMapper;

    public BodyProfileService(BodyProfileMapper bodyProfileMapper) {
        this.bodyProfileMapper = bodyProfileMapper;
    }

    public Map<String, Object> get(Long userId) {
        BodyProfile profile = bodyProfileMapper.findByUserId(userId);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("profile", profile);
        data.put("complete", isComplete(profile));
        return data;
    }

    @Transactional
    public Map<String, Object> save(Long userId, BodyProfile input) {
        validate(input);
        BodyProfile existing = bodyProfileMapper.findByUserId(userId);
        input.setUserId(userId);
        if (input.getFitPreference() == null || input.getFitPreference().isBlank()) {
            input.setFitPreference("FIT");
        }
        if (existing == null) {
            bodyProfileMapper.insert(input);
        } else {
            bodyProfileMapper.update(input);
        }
        return get(userId);
    }

    /** 硬性过滤至少需要胸/腰/臀三项，缺任意一项就降级为通用推荐 */
    public boolean isComplete(BodyProfile profile) {
        return profile != null
                && profile.getBust() != null
                && profile.getWaist() != null
                && profile.getHip() != null;
    }

    private void validate(BodyProfile p) {
        checkRange(p.getHeight(), 120, 220, "身高");
        checkRange(p.getWeight(), 30, 150, "体重");
        checkRange(p.getBust(), 60, 140, "胸围");
        checkRange(p.getWaist(), 45, 140, "腰围");
        checkRange(p.getHip(), 60, 150, "臀围");
        checkRange(p.getShoulder(), 28, 60, "肩宽");
        if (p.getBodyType() != null && !p.getBodyType().isBlank()) {
            String[] allowed = {"PEAR", "APPLE", "HOURGLASS", "RECTANGLE", "INVERTED_TRIANGLE"};
            boolean ok = false;
            for (String s : allowed) {
                if (s.equals(p.getBodyType())) {
                    ok = true;
                    break;
                }
            }
            if (!ok) {
                throw new BizException("体型类型不合法");
            }
        }
        if (p.getFitPreference() != null && !p.getFitPreference().isBlank()) {
            String v = p.getFitPreference();
            if (!v.equals("LOOSE") && !v.equals("FIT") && !v.equals("TIGHT")) {
                throw new BizException("宽松/修身偏好取值不合法");
            }
        }
    }

    private void checkRange(BigDecimal value, int min, int max, String label) {
        if (value == null) {
            return;
        }
        if (value.doubleValue() < min || value.doubleValue() > max) {
            throw new BizException(label + "应在 " + min + "-" + max + " 之间");
        }
    }
}
