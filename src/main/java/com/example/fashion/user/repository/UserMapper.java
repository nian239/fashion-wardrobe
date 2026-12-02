package com.example.fashion.user.repository;

import com.example.fashion.user.domain.User;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface UserMapper {

    @Select("SELECT * FROM user WHERE username = #{username}")
    User findByUsername(String username);

    @Select("SELECT * FROM user WHERE id = #{id}")
    User findById(Long id);

    @Insert("""
            INSERT INTO user (username, password_hash, nickname, phone, role, status, created_at, updated_at)
            VALUES (#{username}, #{passwordHash}, #{nickname}, #{phone}, #{role}, #{status},
                    CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(User user);

    @Update("UPDATE user SET status = #{status}, updated_at = CURRENT_TIMESTAMP WHERE id = #{id}")
    int updateStatus(@Param("id") Long id, @Param("status") String status);

    @Update("UPDATE user SET nickname = #{nickname}, phone = #{phone}, updated_at = CURRENT_TIMESTAMP WHERE id = #{id}")
    int updateProfile(@Param("id") Long id, @Param("nickname") String nickname, @Param("phone") String phone);

    @Update("UPDATE `user` SET avatar_url = #{avatarUrl}, updated_at = CURRENT_TIMESTAMP WHERE id = #{id}")
    int updateAvatar(@Param("id") Long id, @Param("avatarUrl") String avatarUrl);

    /** 商家入驻审核通过后升级角色（USER → MERCHANT），与 merchant.status 在同一事务内完成 */
    @Update("UPDATE user SET role = #{role}, updated_at = CURRENT_TIMESTAMP WHERE id = #{id}")
    int updateRole(@Param("id") Long id, @Param("role") String role);

    @Select("SELECT * FROM user WHERE role = #{role} ORDER BY id DESC LIMIT #{limit} OFFSET #{offset}")
    List<User> pageByRole(@Param("role") String role, @Param("limit") int limit, @Param("offset") int offset);

    @Select("SELECT * FROM user ORDER BY id DESC LIMIT #{limit} OFFSET #{offset}")
    List<User> page(@Param("limit") int limit, @Param("offset") int offset);

    @Select("SELECT COUNT(*) FROM user")
    long countAll();

    /**
     * 登出 / 强制下线：递增 token_version，令该用户此前签发的所有 JWT 立即失效。
     * @return 受影响行数
     */
    @Update("UPDATE `user` SET token_version = token_version + 1, updated_at = CURRENT_TIMESTAMP WHERE id = #{id}")
    int incrementTokenVersion(@Param("id") Long id);

    /** 批量按 id 取用户（消除列表装配时的 N+1） */
    @Select("""
            <script>
            SELECT * FROM `user` WHERE id IN
            <foreach collection="ids" item="uid" open="(" separator="," close=")">#{uid}</foreach>
            </script>
            """)
    List<User> findByIds(@Param("ids") List<Long> ids);
}
