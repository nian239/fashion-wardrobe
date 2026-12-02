package com.example.fashion.user.repository;

import com.example.fashion.user.domain.UserAddress;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 收货地址持久化（P0-4）。所有查询/写入都带 user_id，越权由 Service 层校验归属。
 */
@Mapper
public interface AddressMapper {

    @Insert("""
            INSERT INTO user_address (user_id, receiver, phone, province, city, district, detail, is_default)
            VALUES (#{userId}, #{receiver}, #{phone}, #{province}, #{city}, #{district}, #{detail}, #{isDefault})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(UserAddress address);

    @Update("""
            UPDATE user_address SET receiver = #{receiver}, phone = #{phone}, province = #{province},
                   city = #{city}, district = #{district}, detail = #{detail}
            WHERE id = #{id} AND user_id = #{userId}
            """)
    int update(UserAddress address);

    @Delete("DELETE FROM user_address WHERE id = #{id} AND user_id = #{userId}")
    int delete(@Param("id") Long id, @Param("userId") Long userId);

    @Select("SELECT * FROM user_address WHERE id = #{id}")
    UserAddress findById(Long id);

    @Select("SELECT * FROM user_address WHERE user_id = #{userId} ORDER BY is_default DESC, id DESC")
    List<UserAddress> listByUser(Long userId);

    @Select("SELECT * FROM user_address WHERE user_id = #{userId} AND is_default = 1 LIMIT 1")
    UserAddress findDefault(Long userId);

    @Select("SELECT COUNT(*) FROM user_address WHERE user_id = #{userId}")
    int countByUser(Long userId);

    /** 设默认：先清掉该用户其他地址的默认标记（事务内） */
    @Update("UPDATE user_address SET is_default = 0 WHERE user_id = #{userId}")
    int clearDefault(Long userId);

    @Update("UPDATE user_address SET is_default = 1 WHERE id = #{id} AND user_id = #{userId}")
    int setDefault(@Param("id") Long id, @Param("userId") Long userId);

    /** 删除默认地址后，把最新一个地址补为默认 */
    @Update("""
            UPDATE user_address SET is_default = 1
            WHERE id = (SELECT id FROM (SELECT id FROM user_address WHERE user_id = #{userId}
                        ORDER BY id DESC LIMIT 1) t) AND user_id = #{userId}
            """)
    int promoteNewestToDefault(Long userId);
}
