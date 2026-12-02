package com.example.fashion.order.controller;

import com.example.fashion.auth.RequireAuth;
import com.example.fashion.auth.Role;
import com.example.fashion.common.R;
import com.example.fashion.common.UserContext;
import com.example.fashion.order.service.RefundService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 买家侧退款申请（P0-3）。退款是买家资产行为，仅 Role.USER。
 * 商家侧审核接口在 MerchantController（Role.MERCHANT），数据归属在 Service 层校验。
 */
@RestController
@RequestMapping("/api/refunds")
@RequireAuth(Role.USER)
public class RefundController {

    private final RefundService refundService;

    public RefundController(RefundService refundService) {
        this.refundService = refundService;
    }

    public record ReturnShipReq(@NotBlank @Size(max = 40) String company,
                                @NotBlank @Size(max = 60) String tracking) {
    }

    @PostMapping
    public R<Map<String, Object>> apply(@Valid @RequestBody RefundService.RefundApplyReq req) {
        return R.ok(refundService.apply(UserContext.userId(), req));
    }

    @GetMapping("/mine")
    public R<List<Map<String, Object>>> mine() {
        return R.ok(refundService.listMine(UserContext.userId()));
    }

    @GetMapping("/{id}")
    public R<Map<String, Object>> detail(@PathVariable Long id) {
        return R.ok(refundService.detail(UserContext.userId(), id, false));
    }

    @PostMapping("/{id}/return-ship")
    public R<Map<String, Object>> returnShip(@PathVariable Long id, @Valid @RequestBody ReturnShipReq req) {
        return R.ok(refundService.fillReturnShipping(UserContext.userId(), id,
                req == null ? null : req.company(), req == null ? null : req.tracking()));
    }
}
