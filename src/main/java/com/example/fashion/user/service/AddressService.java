package com.example.fashion.user.service;

import com.example.fashion.common.BizException;
import com.example.fashion.user.domain.UserAddress;
import com.example.fashion.user.repository.AddressMapper;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 收货地址簿（P0-4 / 设计 04 第二部分）。
 * <p>
 * - 每用户最多 10 个地址；
 * - 设默认时同用户其他地址置 0（事务内）；
 * - 删默认地址后自动把最新一个补为默认；
 * - 数据全部按登录 userId 定位，越权 40300（通过 WHERE user_id 隔离 + 前置归属校验）。
 */
@Service
public class AddressService {

    private static final int MAX_ADDRESSES = 10;
    private static final Pattern PHONE = Pattern.compile("^1\\d{10}$");

    private final AddressMapper addressMapper;

    public AddressService(AddressMapper addressMapper) {
        this.addressMapper = addressMapper;
    }

    public record AddressReq(@NotBlank @Size(max = 40) String receiver,
                             @NotBlank @jakarta.validation.constraints.Pattern(regexp = "^1[3-9]\\d{9}$",
                                     message = "手机号格式不正确（应为 11 位数字）") String phone,
                             @Size(max = 40) String province,
                             @Size(max = 40) String city,
                             @Size(max = 40) String district,
                             @NotBlank @Size(max = 255) String detail,
                             Boolean isDefault) {
    }

    public Map<String, Object> list(Long userId) {
        List<UserAddress> rows = addressMapper.listByUser(userId);
        List<Map<String, Object>> list = new ArrayList<>();
        for (UserAddress a : rows) {
            list.add(view(a));
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("list", list);
        data.put("total", list.size());
        return data;
    }

    public Map<String, Object> defaultAddress(Long userId) {
        UserAddress a = addressMapper.findDefault(userId);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("address", a == null ? null : view(a));
        return data;
    }

    @Transactional
    public Map<String, Object> create(Long userId, AddressReq req) {
        validate(req);
        if (addressMapper.countByUser(userId) >= MAX_ADDRESSES) {
            throw new BizException("最多保存 " + MAX_ADDRESSES + " 个收货地址");
        }
        UserAddress a = new UserAddress();
        a.setUserId(userId);
        applyReq(a, req);
        boolean wantDefault = Boolean.TRUE.equals(req.isDefault()) || addressMapper.countByUser(userId) == 0;
        a.setIsDefault(wantDefault ? 1 : 0);
        if (wantDefault) {
            addressMapper.clearDefault(userId);
        }
        addressMapper.insert(a);
        return view(addressMapper.findById(a.getId()));
    }

    @Transactional
    public Map<String, Object> update(Long userId, Long id, AddressReq req) {
        validate(req);
        UserAddress existing = requireOwned(userId, id);
        UserAddress a = new UserAddress();
        a.setId(id);
        a.setUserId(userId);
        applyReq(a, req);
        a.setIsDefault(existing.getIsDefault());
        addressMapper.update(a);
        if (Boolean.TRUE.equals(req.isDefault()) && (existing.getIsDefault() == null || existing.getIsDefault() != 1)) {
            setDefaultInternal(userId, id);
        }
        return view(addressMapper.findById(id));
    }

    @Transactional
    public void delete(Long userId, Long id) {
        UserAddress existing = requireOwned(userId, id);
        boolean wasDefault = existing.getIsDefault() != null && existing.getIsDefault() == 1;
        addressMapper.delete(id, userId);
        if (wasDefault && addressMapper.countByUser(userId) > 0) {
            addressMapper.promoteNewestToDefault(userId);
        }
    }

    @Transactional
    public Map<String, Object> setDefault(Long userId, Long id) {
        requireOwned(userId, id);
        setDefaultInternal(userId, id);
        return view(addressMapper.findById(id));
    }

    private void setDefaultInternal(Long userId, Long id) {
        addressMapper.clearDefault(userId);
        addressMapper.setDefault(id, userId);
    }

    private UserAddress requireOwned(Long userId, Long id) {
        UserAddress a = addressMapper.findById(id);
        if (a == null) {
            throw BizException.notFound("地址不存在");
        }
        if (!a.getUserId().equals(userId)) {
            throw BizException.forbidden("无权操作他人的地址");
        }
        return a;
    }

    private void applyReq(UserAddress a, AddressReq req) {
        a.setReceiver(req.receiver().trim());
        a.setPhone(req.phone().trim());
        a.setProvince(trimToNull(req.province()));
        a.setCity(trimToNull(req.city()));
        a.setDistrict(trimToNull(req.district()));
        a.setDetail(req.detail().trim());
    }

    private void validate(AddressReq req) {
        if (req == null || req.receiver() == null || req.receiver().isBlank()) {
            throw new BizException("请填写收货人");
        }
        if (req.receiver().trim().length() > 40) {
            throw new BizException("收货人姓名不超过 40 字");
        }
        if (req.phone() == null || !PHONE.matcher(req.phone().trim()).matches()) {
            throw new BizException("手机号格式不正确（应为 11 位数字）");
        }
        if (req.detail() == null || req.detail().isBlank()) {
            throw new BizException("请填写详细地址");
        }
        if (req.detail().trim().length() > 255) {
            throw new BizException("详细地址不超过 255 字");
        }
    }

    private String trimToNull(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        return s.trim();
    }

    private Map<String, Object> view(UserAddress a) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", a.getId());
        data.put("receiver", a.getReceiver());
        data.put("phone", a.getPhone());
        data.put("province", a.getProvince());
        data.put("city", a.getCity());
        data.put("district", a.getDistrict());
        data.put("detail", a.getDetail());
        StringBuilder full = new StringBuilder();
        if (a.getProvince() != null) full.append(a.getProvince());
        if (a.getCity() != null) full.append(a.getCity());
        if (a.getDistrict() != null) full.append(a.getDistrict());
        if (a.getDetail() != null) full.append(a.getDetail());
        data.put("fullAddress", full.toString());
        data.put("isDefault", a.getIsDefault() != null && a.getIsDefault() == 1);
        return data;
    }
}
