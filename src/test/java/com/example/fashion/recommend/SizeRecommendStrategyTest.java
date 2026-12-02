package com.example.fashion.recommend;

import com.example.fashion.admin.repository.AppConfigMapper;
import com.example.fashion.product.domain.SizeSpec;
import com.example.fashion.recommend.model.FitStatus;
import com.example.fashion.recommend.model.SkuMatch;
import com.example.fashion.recommend.service.RecommendParams;
import com.example.fashion.recommend.strategy.BodyMeasureStrategy;
import com.example.fashion.recommend.strategy.PreferenceStrategy;
import com.example.fashion.recommend.strategy.RecommendContext;
import com.example.fashion.user.domain.BodyProfile;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 尺码推荐策略单元测试：等价类 + 边界值。
 * 不依赖数据库与 Spring 容器，毫秒级执行。
 */
class SizeRecommendStrategyTest {

    private final BodyMeasureStrategy hardFilter = new BodyMeasureStrategy();
    private final PreferenceStrategy preference = new PreferenceStrategy();

    private RecommendContext ctx(String fitPreference) {
        AppConfigMapper mapper = mock(AppConfigMapper.class);
        when(mapper.findValue(anyString())).thenReturn(null); // 全部走默认参数
        BodyProfile p = new BodyProfile();
        p.setBust(bd(86));
        p.setWaist(bd(66));
        p.setHip(bd(90));
        p.setShoulder(bd(37));
        p.setFitPreference(fitPreference);
        return new RecommendContext(p, new RecommendParams(mapper));
    }

    private SizeSpec spec(double chestMin, double chestMax) {
        SizeSpec s = new SizeSpec();
        s.setChestMin(bd(chestMin));
        s.setChestMax(bd(chestMax));
        s.setWaistMin(bd(62));
        s.setWaistMax(bd(70));
        s.setHipMin(bd(86));
        s.setHipMax(bd(94));
        s.setShoulderMin(bd(36));
        s.setShoulderMax(bd(39));
        return s;
    }

    private SkuMatch match() {
        SkuMatch m = new SkuMatch();
        m.setSizeLabel("M");
        return m;
    }

    private static BigDecimal bd(double v) {
        return BigDecimal.valueOf(v);
    }

    @Test
    @DisplayName("胸围落在区间内 → 合身，且分值较高")
    void withinRangeIsSuitable() {
        SkuMatch m = match();
        hardFilter.apply(spec(82, 88), m, ctx("FIT"));
        assertEquals(FitStatus.SUITABLE, m.getFitStatus());
        assertTrue(m.getScore() >= 80, "合身应给出较高匹配度，实际 " + m.getScore());
    }

    @Test
    @DisplayName("胸围超出上界 2cm（≤ 默认容差 3cm）→ 偏紧")
    void slightlyOverMaxIsTight() {
        SkuMatch m = match();
        hardFilter.apply(spec(80, 84), m, ctx("FIT")); // 86 超出 84 共 2cm
        assertEquals(FitStatus.TIGHT, m.getFitStatus());
    }

    @Test
    @DisplayName("胸围超出上界 6cm（> 容差）→ 不可穿")
    void farOverMaxIsUnwearable() {
        SkuMatch m = match();
        hardFilter.apply(spec(74, 80), m, ctx("FIT")); // 86 超出 80 共 6cm
        assertEquals(FitStatus.UNWEARABLE, m.getFitStatus());
        assertTrue(m.getScore() < 70, "不可穿应显著降分，实际 " + m.getScore());
    }

    @Test
    @DisplayName("胸围低于下界 4cm（≤ 默认容差 8cm）→ 偏松")
    void underMinIsLoose() {
        SkuMatch m = match();
        hardFilter.apply(spec(90, 96), m, ctx("FIT")); // 86 低于 90 共 4cm
        assertEquals(FitStatus.LOOSE, m.getFitStatus());
    }

    @Test
    @DisplayName("边界值：胸围正好等于上界 → 合身")
    void exactlyAtMaxIsSuitable() {
        SkuMatch m = match();
        hardFilter.apply(spec(82, 86), m, ctx("FIT")); // max = 86，恰好相等
        assertEquals(FitStatus.SUITABLE, m.getFitStatus());
    }

    @Test
    @DisplayName("宽松偏好：同等基础分下，偏大尺码被加权到更高分")
    void loosePreferenceFavorsRoomierSize() {
        SizeSpec roomy = spec(92, 100);   // 中心 96，比胸围 86 宽松 10cm
        SizeSpec snug = spec(84, 90);     // 中心 87，仅宽松 1cm

        // 单独验证第二层策略：给定相同基础分，观察加权方向（不叠加硬过滤惩罚）
        SkuMatch roomyMatch = match();
        roomyMatch.setScore(80);
        preference.apply(roomy, roomyMatch, ctx("LOOSE"));

        SkuMatch snugMatch = match();
        snugMatch.setScore(80);
        preference.apply(snug, snugMatch, ctx("LOOSE"));

        assertTrue(roomyMatch.getScore() > snugMatch.getScore(),
                "宽松偏好下偏大尺码应更高分，实际 " + roomyMatch.getScore() + " vs " + snugMatch.getScore());
    }

    @Test
    @DisplayName("修身偏好：同等基础分下，贴合尺码被加权到更高分")
    void tightPreferenceFavorsSnugSize() {
        SizeSpec roomy = spec(92, 100);
        SizeSpec snug = spec(84, 90);

        SkuMatch roomyMatch = match();
        roomyMatch.setScore(80);
        preference.apply(roomy, roomyMatch, ctx("TIGHT"));

        SkuMatch snugMatch = match();
        snugMatch.setScore(80);
        preference.apply(snug, snugMatch, ctx("TIGHT"));

        assertTrue(snugMatch.getScore() > roomyMatch.getScore(),
                "修身偏好下贴合尺码应更高分，实际 " + snugMatch.getScore() + " vs " + roomyMatch.getScore());
    }

    @Test
    @DisplayName("偏松惩罚不会被偏好加权抵消（安全边界）")
    void preferenceCannotOverrideHardFilterPenalty() {
        SizeSpec tooLoose = spec(92, 100); // 低于下界 6cm，硬过滤判偏松并扣分
        SkuMatch m = match();
        hardFilter.apply(tooLoose, m, ctx("LOOSE"));
        int base = m.getScore();
        preference.apply(tooLoose, m, ctx("LOOSE"));
        assertTrue(m.getScore() - base <= 8, "偏好加权上限为 8 分，应无法覆盖硬性过滤的判断");
        assertEquals(FitStatus.LOOSE, m.getFitStatus());
    }
}
