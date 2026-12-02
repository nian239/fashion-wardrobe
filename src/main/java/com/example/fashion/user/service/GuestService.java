package com.example.fashion.user.service;

import com.example.fashion.common.BizException;
import com.example.fashion.user.repository.GuestSessionMapper;
import com.example.fashion.wardrobe.domain.WardrobeItem;
import com.example.fashion.wardrobe.repository.WardrobeItemMapper;
import com.example.fashion.wardrobe.repository.WardrobeOutfitMapper;
import com.example.fashion.wardrobe.repository.WardrobeRoomMapper;
import com.example.fashion.wardrobe.repository.WishlistMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 游客身份与数据合并。
 * <p>
 * 衣橱改为登录专属后，历史游客数据的处置（对应产品决策 5）：
 * <ul>
 *   <li>带 product_id 的游客衣物 → 转入该用户的「想买收藏」（去重），因为它们本质是"看中的商品"；</li>
 *   <li>无 product_id 的游客衣物 → 直接丢弃（游客不可能登记自有衣物）；</li>
 *   <li>room / outfit → 统计数量后直接丢弃（房间已从"衣帽间"降级为场景标签，搭配引用的是自有衣物）。</li>
 * </ul>
 * 合并全部在一个事务内完成，失败整体回滚。
 */
@Service
public class GuestService {

    private static final String GUEST = "GUEST";
    private static final String USER = "USER";

    private final GuestSessionMapper guestSessionMapper;
    private final WardrobeRoomMapper roomMapper;
    private final WardrobeItemMapper itemMapper;
    private final WardrobeOutfitMapper outfitMapper;
    private final WishlistMapper wishlistMapper;

    public GuestService(GuestSessionMapper guestSessionMapper, WardrobeRoomMapper roomMapper,
                        WardrobeItemMapper itemMapper, WardrobeOutfitMapper outfitMapper,
                        WishlistMapper wishlistMapper) {
        this.guestSessionMapper = guestSessionMapper;
        this.roomMapper = roomMapper;
        this.itemMapper = itemMapper;
        this.outfitMapper = outfitMapper;
        this.wishlistMapper = wishlistMapper;
    }

    /** 确保游客会话存在（首次进入时落库，便于统计与后续合并） */
    @Transactional
    public Map<String, Object> ensureSession(String guestId) {
        if (guestId == null || guestId.isBlank()) {
            throw new BizException("游客标识无效");
        }
        Map<String, Object> existing = guestSessionMapper.findByGuestId(guestId);
        if (existing == null) {
            guestSessionMapper.insert(guestId);
        } else {
            guestSessionMapper.touch(guestId);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("guestId", guestId);
        data.put("rooms", roomMapper.listByOwner(GUEST, guestId).size());
        data.put("wishlist", wishlistMapper.countByOwner(GUEST, guestId));
        return data;
    }

    /**
     * 登录后合并游客数据：把游客看过/收藏的商品并到用户名下的「想买收藏」，其余丢弃。
     *
     * @return summary：{rooms:0, items:0, outfits:0, wishlist: 合并后的收藏总数（含由衣物转来的）, mergedToUserId}
     */
    @Transactional
    public Map<String, Object> merge(String guestId, Long userId) {
        if (guestId == null || guestId.isBlank()) {
            return skippedSummary(userId, "当前无游客标识");
        }
        // R-07：已合并的 guest_session 直接跳过，避免 A 退出后 B 登录把 A 的游客数据并走
        if (guestSessionMapper.findMergedUserId(guestId) != null) {
            return skippedSummary(userId, "该游客会话已合并，跳过");
        }
        // 历史游客可能没有 session 行（没访问过 /api/guest/session），补建后再认领
        if (guestSessionMapper.findByGuestId(guestId) == null) {
            guestSessionMapper.insert(guestId);
        }
        // R-07：幂等认领放在事务开头，并发重复登录只有一个能继续处理；失败回滚时认领一起撤销
        if (guestSessionMapper.markMergedIfUnmerged(guestId, userId) == 0) {
            return skippedSummary(userId, "该游客会话已被其他账号合并，跳过");
        }

        String uid = String.valueOf(userId);
        int discardedRooms = roomMapper.listByOwner(GUEST, guestId).size();
        int discardedOutfits = outfitMapper.countByOwner(GUEST, guestId);
        List<WardrobeItem> guestItems = itemMapper.listByOwner(GUEST, guestId, null, null, null, null);

        // ① 带 product_id 的游客衣物 → 想买收藏（去重）
        for (WardrobeItem item : guestItems) {
            if (item.getProductId() == null) {
                continue;
            }
            if (wishlistMapper.countExists(USER, uid, item.getProductId()) > 0) {
                continue;
            }
            wishlistMapper.insert(USER, uid, item.getProductId());
        }
        // ② 游客衣物 / 搭配 / 房间全部丢弃
        itemMapper.deleteByOwner(GUEST, guestId);
        outfitMapper.deleteByOwner(GUEST, guestId);
        roomMapper.deleteByOwner(GUEST, guestId);
        // ③ 游客原本的想买收藏转移到用户名下（已有同款则跳过）
        wishlistMapper.transferToUser(guestId, uid);
        wishlistMapper.deleteGuestLeftover(guestId);
        // merged_user_id 已在方法开头幂等认领，此处不再重复写入

        int mergedWishlist = wishlistMapper.countByOwner(USER, uid);
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("rooms", 0);
        summary.put("items", 0);
        summary.put("outfits", 0);
        summary.put("wishlist", mergedWishlist);
        summary.put("discardedRooms", discardedRooms);
        summary.put("discardedItems", guestItems.size());
        summary.put("discardedOutfits", discardedOutfits);
        summary.put("mergedToUserId", userId);
        summary.put("merged", true);
        return summary;
    }

    /** 幂等跳过时的统一返回结构：字段与正常 merge 一致，前端无需分支处理 */
    private Map<String, Object> skippedSummary(Long userId, String reason) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("rooms", 0);
        summary.put("items", 0);
        summary.put("outfits", 0);
        summary.put("wishlist", wishlistMapper.countByOwner(USER, String.valueOf(userId)));
        summary.put("discardedRooms", 0);
        summary.put("discardedItems", 0);
        summary.put("discardedOutfits", 0);
        summary.put("mergedToUserId", userId);
        summary.put("merged", false);
        summary.put("reason", reason);
        return summary;
    }
}
