package com.example.fashion.merchant.repository;

import com.example.fashion.merchant.domain.Merchant;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Map;

@Mapper
public interface MerchantMapper {

    @Select("SELECT * FROM merchant WHERE user_id = #{userId}")
    Merchant findByUserId(Long userId);

    @Select("SELECT * FROM merchant WHERE id = #{id}")
    Merchant findById(Long id);

    @Insert("""
            INSERT INTO merchant (user_id, merchant_name, contact, contact_phone, main_category, business_license,
                                  status, reject_reason, applied_at, audited_at, created_at)
            VALUES (#{userId}, #{merchantName}, #{contact}, #{contactPhone}, #{mainCategory}, #{businessLicense},
                    #{status}, #{rejectReason}, #{appliedAt}, #{auditedAt}, CURRENT_TIMESTAMP)
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(Merchant merchant);

    /** 重新提交申请：同一 user_id 只维护一行，重提时清空驳回原因与审核时间 */
    @Update("""
            UPDATE merchant SET merchant_name = #{merchantName}, contact = #{contact}, contact_phone = #{contactPhone},
                   main_category = #{mainCategory}, business_license = #{businessLicense}, status = #{status},
                   reject_reason = #{rejectReason}, applied_at = #{appliedAt}, audited_at = #{auditedAt}
            WHERE id = #{id}
            """)
    int updateApplication(Merchant merchant);

    /** 审核结果回写 */
    @Update("""
            UPDATE merchant SET status = #{status}, reject_reason = #{rejectReason}, audited_at = CURRENT_TIMESTAMP
            WHERE id = #{id}
            """)
    int updateAudit(@Param("id") Long id, @Param("status") String status,
                    @Param("rejectReason") String rejectReason);

    /** 按登录账号联动商家状态（管理员禁用/恢复商家账号时同步） */
    @Update("UPDATE merchant SET status = #{status} WHERE user_id = #{userId}")
    int updateStatusByUserId(@Param("userId") Long userId, @Param("status") String status);

    @Select("SELECT COUNT(*) FROM merchant")
    long countAll();

    @Select("SELECT COUNT(*) FROM merchant WHERE status = #{status}")
    long countByStatus(String status);

    /**
     * 入驻申请 / 商家列表（status 为空时返回全部商家），店铺名来自 shop 表，避免申请表单字段无处安放。
     */
    @Select("""
            <script>
            SELECT m.id AS merchantId, m.user_id AS userId, m.merchant_name AS merchantName,
                   m.contact AS contact, m.contact_phone AS contactPhone, m.main_category AS mainCategory,
                   m.business_license AS businessLicense, m.status AS status, m.reject_reason AS rejectReason,
                   m.applied_at AS appliedAt, m.audited_at AS auditedAt, m.created_at AS createdAt,
                   s.shop_name AS shopName, s.description AS shopDescription, s.status AS shopStatus
            FROM merchant m LEFT JOIN shop s ON s.merchant_id = m.id
            <where>
              <if test="status != null and status != ''"> AND m.status = #{status} </if>
            </where>
            ORDER BY m.applied_at DESC, m.id DESC
            LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<Map<String, Object>> findApplications(@Param("status") String status,
                                              @Param("limit") int limit,
                                              @Param("offset") int offset);

    @Select("""
            <script>
            SELECT COUNT(*) FROM merchant m
            <where>
              <if test="status != null and status != ''"> AND m.status = #{status} </if>
            </where>
            </script>
            """)
    long countApplications(@Param("status") String status);
}
