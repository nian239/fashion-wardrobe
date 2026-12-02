package com.example.fashion.merchant.repository;

import com.example.fashion.merchant.domain.Shop;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface ShopMapper {

    @Select("SELECT * FROM shop WHERE merchant_id = #{merchantId}")
    Shop findByMerchantId(Long merchantId);

    @Select("SELECT * FROM shop WHERE id = #{id}")
    Shop findById(Long id);

    @Insert("""
            INSERT INTO shop (merchant_id, shop_name, description, logo_url, status, created_at)
            VALUES (#{merchantId}, #{shopName}, #{description}, #{logoUrl}, #{status}, CURRENT_TIMESTAMP)
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(Shop shop);

    @Update("""
            UPDATE shop SET shop_name = #{shopName}, description = #{description}, logo_url = #{logoUrl}
            WHERE merchant_id = #{merchantId}
            """)
    int update(Shop shop);

    /** 入驻流程用：申请中 PENDING → 审核通过 OPEN / 禁用 CLOSED */
    @Update("UPDATE shop SET status = #{status} WHERE merchant_id = #{merchantId}")
    int updateStatus(@Param("merchantId") Long merchantId, @Param("status") String status);
}
