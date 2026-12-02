package com.example.fashion.product.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 评价身份展示规则：服饰尺码是相对值，身高体重能帮助买家判断；
 * 鞋/包/配饰尺码固定或均码，评价不展示身材。
 */
class CategoryBodyReferenceTest {

    @Test
    @DisplayName("服饰类展示身高体重")
    void apparelNeedsBody() {
        assertTrue(Category.needsBodyReference("TOP"));
        assertTrue(Category.needsBodyReference("BOTTOM"));
        assertTrue(Category.needsBodyReference("OUTER"));
        assertTrue(Category.needsBodyReference("DRESS"));
    }

    @Test
    @DisplayName("鞋/包/配饰不展示身高体重")
    void nonApparelSkipsBody() {
        assertFalse(Category.needsBodyReference("SHOES"));
        assertFalse(Category.needsBodyReference("BAG"));
        assertFalse(Category.needsBodyReference("ACCESSORY"));
        assertFalse(Category.needsBodyReference(null));
    }
}
