package com.example.fashion.wardrobe.controller;

import com.example.fashion.auth.RequireAuth;
import com.example.fashion.auth.Role;
import com.example.fashion.common.R;
import com.example.fashion.wardrobe.service.FillService;
import com.example.fashion.wardrobe.service.MatchService;
import com.example.fashion.wardrobe.service.OutfitService;
import com.example.fashion.wardrobe.service.WardrobeExtendedService;
import com.example.fashion.wardrobe.service.WardrobeService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 衣帽间：我的衣物 / 我的搭配 / 缺件补齐（+ 场景分组）。
 * <p>
 * 衣橱是"个人资产"，仅登录的普通用户（Role.USER）可以访问：游客与商家/管理员一律被拦截器拦下
 * （游客 40100，商家/管理员 40300）。
 */
@RestController
@RequestMapping("/api/wardrobe")
@RequireAuth(Role.USER)
public class WardrobeController {

    private final WardrobeService wardrobeService;
    private final MatchService matchService;
    private final OutfitService outfitService;
    private final FillService fillService;
    private final WardrobeExtendedService extendedService;

    public WardrobeController(WardrobeService wardrobeService, MatchService matchService,
                              OutfitService outfitService, FillService fillService,
                              WardrobeExtendedService extendedService) {
        this.wardrobeService = wardrobeService;
        this.matchService = matchService;
        this.outfitService = outfitService;
        this.fillService = fillService;
        this.extendedService = extendedService;
    }

    public record RoomReq(@NotBlank @Size(max = 60) String roomName,
                           @Positive Long styleTagId,
                           @Size(max = 255) String coverUrl,
                           @Min(0) @Max(9999) Integer sortNo) {
    }

    /** 衣物录入/编辑入参：带 productId 时可省略 name/category/colorCode（用商品快照补齐） */
    public record ItemReq(@Size(max = 120) String name,
                          @Size(max = 20) String category,
                          @Size(max = 20) String colorCode,
                          @Size(max = 20) String season,
                          @Size(max = 10) String thickness,
                          @Size(max = 20) String occasion,
                          @Size(max = 255) String imageUrl,
                          @Size(max = 20) String sizeLabel,
                          @Positive Long productId,
                          @Positive Long roomId,
                          @DecimalMin("0.0") @Digits(integer = 8, fraction = 2) java.math.BigDecimal purchasePrice,
                          java.time.LocalDate purchaseDate) {
    }

    public record OutfitReq(@Positive Long roomId, @Positive Long topItemId, @Positive Long bottomItemId,
                            @Positive Long bagItemId,
                            @Positive Long dressItemId, @Positive Long shoesItemId,
                            @Size(max = 20) List<Long> accessoryItemIds,
                            @Size(max = 80) String outfitName, @Size(max = 255) String previewUrl) {
    }

    /** FR-5 批量导入 / FR-6 批量操作入参 */
    public record BatchItemReq(@NotNull @Size(min = 1, max = 100) List<@Valid ItemReq> items) {
    }

    public record BatchIdsReq(@NotNull @Size(min = 1, max = 200) List<@Positive Long> itemIds,
                               @Positive Long roomId) {
    }

    public record WearReq(@Positive Long outfitId, @Positive Long itemId) {
    }

    public record FeedbackReq(@NotBlank @Size(max = 20) String feedback) {
    }

    public record RenameReq(@NotBlank String roomName) {
    }

    /* ---------------- 场景分组 ---------------- */

    @GetMapping("/rooms")
    public R<List<Map<String, Object>>> rooms() {
        return R.ok(wardrobeService.rooms());
    }

    @PostMapping("/rooms")
    public R<Map<String, Object>> createRoom(@Valid @RequestBody RoomReq req) {
        return R.ok(wardrobeService.createRoom(req.roomName(), req.styleTagId(), req.coverUrl()));
    }

    @PutMapping("/rooms/{roomId}")
    public R<Map<String, Object>> updateRoom(@PathVariable Long roomId, @Valid @RequestBody RoomReq req) {
        return R.ok(wardrobeService.updateRoom(roomId, req.roomName(), req.styleTagId(), req.coverUrl(), req.sortNo()));
    }

    @DeleteMapping("/rooms/{roomId}")
    public R<Void> deleteRoom(@PathVariable Long roomId) {
        wardrobeService.deleteRoom(roomId);
        return R.ok();
    }

    @GetMapping("/rooms/{roomId}/items")
    public R<List<Map<String, Object>>> roomItems(@PathVariable Long roomId,
                                                  @RequestParam(required = false) String category) {
        return R.ok(wardrobeService.roomItems(roomId, category));
    }

    /* ---------------- ① 我的衣物 ---------------- */

    @GetMapping("/items")
    public R<List<Map<String, Object>>> items(@RequestParam(required = false) String category,
                                              @RequestParam(required = false) String season,
                                              @RequestParam(required = false) String occasion,
                                              @RequestParam(required = false) String status) {
        return R.ok(wardrobeService.items(category, season, occasion, status));
    }

    @PostMapping("/items")
    public R<Map<String, Object>> addItem(@Valid @RequestBody ItemReq req) {
        return R.ok(wardrobeService.addItem(toServiceReq(req)));
    }

    @PutMapping("/items/{itemId}")
    public R<Map<String, Object>> updateItem(@PathVariable Long itemId, @Valid @RequestBody ItemReq req) {
        return R.ok(wardrobeService.updateItem(itemId, toServiceReq(req)));
    }

    @PostMapping("/items/{itemId}/retire")
    public R<Map<String, Object>> retireItem(@PathVariable Long itemId) {
        return R.ok(wardrobeService.retireItem(itemId));
    }

    @DeleteMapping("/items/{itemId}")
    public R<Void> removeItem(@PathVariable Long itemId) {
        wardrobeService.removeItem(itemId);
        return R.ok();
    }

    /* ---------------- ② 我的搭配 ---------------- */

    @GetMapping("/outfits")
    public R<List<Map<String, Object>>> outfits() {
        return R.ok(outfitService.list());
    }

    @PostMapping("/outfits")
    public R<Map<String, Object>> saveOutfit(@Valid @RequestBody OutfitReq req) {
        return R.ok(outfitService.save(req.topItemId(), req.bottomItemId(), req.bagItemId(),
                req.dressItemId(), req.shoesItemId(),
                req.accessoryItemIds(), req.outfitName(), req.previewUrl(), req.roomId()));
    }

    @DeleteMapping("/outfits/{outfitId}")
    public R<Void> deleteOutfit(@PathVariable Long outfitId) {
        outfitService.delete(outfitId);
        return R.ok();
    }

    /** 搭配候选：候选源是"我的衣物"，不是商库 */
    @GetMapping("/candidates")
    public R<Map<String, Object>> candidates(@RequestParam String category,
                                             @RequestParam(required = false) Long topItemId,
                                             @RequestParam(required = false) String cursor,
                                             @RequestParam(defaultValue = "10") int size) {
        return R.ok(matchService.candidates(category, topItemId, cursor, size));
    }

    /* ---------------- ③ 缺件补齐（商库） ---------------- */

    @GetMapping("/fill-candidates")
    public R<Map<String, Object>> fillCandidates(@RequestParam String category,
                                                 @RequestParam(required = false) String color,
                                                 @RequestParam(defaultValue = "10") int size) {
        return R.ok(fillService.fillCandidates(category, color, size));
    }

    /* ---------------- 设计06：批量 / 洞察 / 反馈 / 今日穿搭 ---------------- */

    @PostMapping("/items/batch")
    public R<Map<String, Object>> batchAdd(@Valid @RequestBody BatchItemReq req) {
        List<WardrobeService.ItemReq> items = (req.items() == null ? List.<ItemReq>of() : req.items())
                .stream().map(this::toServiceReq).toList();
        return R.ok(Map.of("created", wardrobeService.batchAdd(items)));
    }

    @PostMapping("/items/batch/move")
    public R<Map<String, Object>> batchMove(@Valid @RequestBody BatchIdsReq req) {
        return R.ok(Map.of("moved", wardrobeService.batchMove(req.itemIds(), req.roomId())));
    }

    @PostMapping("/items/batch/retire")
    public R<Map<String, Object>> batchRetire(@Valid @RequestBody BatchIdsReq req) {
        return R.ok(Map.of("retired", wardrobeService.batchRetire(req.itemIds())));
    }

    @DeleteMapping("/items/batch")
    public R<Map<String, Object>> batchDelete(@Valid @RequestBody BatchIdsReq req) {
        return R.ok(Map.of("deleted", wardrobeService.batchDelete(req.itemIds())));
    }

    @GetMapping("/insights")
    public R<Map<String, Object>> insights() {
        return R.ok(extendedService.insights());
    }

    @GetMapping("/style-dna")
    public R<Map<String, Object>> styleDna() {
        return R.ok(extendedService.styleDna());
    }

    @PostMapping("/outfits/{outfitId}/feedback")
    public R<Map<String, Object>> feedback(@PathVariable Long outfitId, @Valid @RequestBody FeedbackReq req) {
        return R.ok(extendedService.feedback(outfitId, req.feedback()));
    }

    @PostMapping("/wear")
    public R<Map<String, Object>> wear(@Valid @RequestBody WearReq req) {
        return R.ok(extendedService.wear(req.outfitId(), req.itemId()));
    }

    @GetMapping("/outfit-of-day")
    public R<Map<String, Object>> outfitOfDay(@RequestParam(required = false) String occasion,
                                              @RequestParam(required = false) String season,
                                              @RequestParam(required = false) String thickness,
                                              @RequestParam(defaultValue = "7") int avoidRecent,
                                              @RequestParam(defaultValue = "0") int seed) {
        return R.ok(extendedService.outfitOfDay(occasion, season, thickness, avoidRecent, seed));
    }

    @GetMapping("/pref")
    public R<Map<String, Object>> fillHint(@RequestParam(required = false) Boolean enabled) {
        return R.ok(extendedService.fillHint(enabled));
    }

    private WardrobeService.ItemReq toServiceReq(ItemReq req) {
        return new WardrobeService.ItemReq(req.name(), req.category(), req.colorCode(), req.season(),
                req.thickness(), req.occasion(), req.imageUrl(), req.sizeLabel(), req.productId(), req.roomId(),
                req.purchasePrice(), req.purchaseDate());
    }
}
