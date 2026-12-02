package com.example.fashion.user.controller;

import com.example.fashion.auth.RequireAuth;
import com.example.fashion.auth.Role;
import com.example.fashion.common.R;
import com.example.fashion.common.UserContext;
import com.example.fashion.user.service.AddressService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import jakarta.validation.Valid;

/**
 * 收货地址簿（P0-4 / 设计 04 第二部分）。个人资产，仅 Role.USER，数据按登录 userId 定位。
 */
@RestController
@RequestMapping("/api/addresses")
@RequireAuth(Role.USER)
public class AddressController {

    private final AddressService addressService;

    public AddressController(AddressService addressService) {
        this.addressService = addressService;
    }

    @GetMapping
    public R<Map<String, Object>> list() {
        return R.ok(addressService.list(UserContext.userId()));
    }

    @GetMapping("/default")
    public R<Map<String, Object>> defaultAddress() {
        return R.ok(addressService.defaultAddress(UserContext.userId()));
    }

    @PostMapping
    public R<Map<String, Object>> create(@Valid @RequestBody AddressService.AddressReq req) {
        return R.ok(addressService.create(UserContext.userId(), req));
    }

    @PutMapping("/{id}")
    public R<Map<String, Object>> update(@PathVariable Long id, @Valid @RequestBody AddressService.AddressReq req) {
        return R.ok(addressService.update(UserContext.userId(), id, req));
    }

    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long id) {
        addressService.delete(UserContext.userId(), id);
        return R.ok();
    }

    @PutMapping("/{id}/default")
    public R<Map<String, Object>> setDefault(@PathVariable Long id) {
        return R.ok(addressService.setDefault(UserContext.userId(), id));
    }
}
