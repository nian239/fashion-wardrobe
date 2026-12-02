package com.example.fashion.wardrobe.repository;

import com.example.fashion.wardrobe.domain.WardrobeItem;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 衣橱衣物访问层。
 * 不再 join product：名称/颜色/季节/图片全部冗余在 wardrobe_item 上，手动录入的衣物同样可用。
 */
@Mapper
public interface WardrobeItemMapper {

    String OWNER_WHERE = """
            <where>
              <if test="ownerType != null and ownerType != ''"> AND owner_type = #{ownerType} </if>
              <if test="ownerId != null and ownerId != ''"> AND owner_id = #{ownerId} </if>
              <if test="category != null and category != ''"> AND category = #{category} </if>
              <if test="season != null and season != ''"> AND season = #{season} </if>
              <if test="occasion != null and occasion != ''"> AND occasion = #{occasion} </if>
              <if test="status != null and status != ''"> AND status = #{status} </if>
            </where>
            """;

    /** 我的衣物全量（支持品类/季节/场合/状态筛选，走 idx_item_owner） */
    @Select("<script> SELECT * FROM wardrobe_item " + OWNER_WHERE + " ORDER BY id DESC </script>")
    List<WardrobeItem> listByOwner(@Param("ownerType") String ownerType,
                                   @Param("ownerId") String ownerId,
                                   @Param("category") String category,
                                   @Param("season") String season,
                                   @Param("occasion") String occasion,
                                   @Param("status") String status);

    /** 搭配候选：我的同品类在穿衣物，按 id 倒序，最多扫描 limit 条 */
    @Select("""
            SELECT * FROM wardrobe_item
            WHERE owner_type = #{ownerType} AND owner_id = #{ownerId}
              AND category = #{category} AND status = #{status}
            ORDER BY id DESC LIMIT #{limit}
            """)
    List<WardrobeItem> listForMatch(@Param("ownerType") String ownerType,
                                    @Param("ownerId") String ownerId,
                                    @Param("category") String category,
                                    @Param("status") String status,
                                    @Param("limit") int limit);

    /** 场景分组内的衣物（保留兼容：按 room 过滤） */
    @Select("""
            <script>
            SELECT * FROM wardrobe_item
            WHERE room_id = #{roomId} AND owner_type = #{ownerType} AND owner_id = #{ownerId}
            <if test="category != null and category != ''"> AND category = #{category} </if>
            ORDER BY id DESC
            </script>
            """)
    List<WardrobeItem> listByRoom(@Param("roomId") Long roomId,
                                  @Param("ownerType") String ownerType,
                                  @Param("ownerId") String ownerId,
                                  @Param("category") String category);

    @Select("SELECT * FROM wardrobe_item WHERE id = #{id}")
    WardrobeItem findById(Long id);

    @Select("""
            <script>
            SELECT * FROM wardrobe_item WHERE id IN
            <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    List<WardrobeItem> listByIds(@Param("ids") List<Long> ids);

    @Insert("""
            INSERT INTO wardrobe_item (owner_type, owner_id, product_id, room_id, order_id, order_item_id,
                                       name, category, color_code, season, thickness, occasion, image_url,
                                       size_label, source, status, purchase_price, purchase_date, wear_count,
                                       created_at, updated_at)
            VALUES (#{ownerType}, #{ownerId}, #{productId}, #{roomId}, #{orderId}, #{orderItemId},
                    #{name}, #{category}, #{colorCode}, #{season}, #{thickness}, #{occasion}, #{imageUrl},
                    #{sizeLabel}, #{source}, #{status}, #{purchasePrice}, #{purchaseDate},
                    IFNULL(#{wearCount}, 0), CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(WardrobeItem item);

    /** 全字段覆盖式更新（归属校验由 WHERE 兜底，service 仍会先做显式校验给出友好提示） */
    @Update("""
            UPDATE wardrobe_item SET name = #{name}, category = #{category}, color_code = #{colorCode},
                   season = #{season}, thickness = #{thickness}, occasion = #{occasion},
                   image_url = #{imageUrl}, size_label = #{sizeLabel}, room_id = #{roomId},
                   status = #{status}, purchase_price = #{purchasePrice}, purchase_date = #{purchaseDate},
                   updated_at = CURRENT_TIMESTAMP
            WHERE id = #{id} AND owner_type = #{ownerType} AND owner_id = #{ownerId}
            """)
    int updateOwned(WardrobeItem item);

    @Update("""
            UPDATE wardrobe_item SET status = #{status}, updated_at = CURRENT_TIMESTAMP
            WHERE id = #{id} AND owner_type = #{ownerType} AND owner_id = #{ownerId}
            """)
    int updateStatusOwned(@Param("id") Long id, @Param("ownerType") String ownerType,
                          @Param("ownerId") String ownerId, @Param("status") String status);

    @Delete("DELETE FROM wardrobe_item WHERE id = #{id} AND owner_type = #{ownerType} AND owner_id = #{ownerId}")
    int deleteOwned(@Param("id") Long id, @Param("ownerType") String ownerType, @Param("ownerId") String ownerId);

    @Delete("DELETE FROM wardrobe_item WHERE owner_type = #{ownerType} AND owner_id = #{ownerId}")
    int deleteByOwner(@Param("ownerType") String ownerType, @Param("ownerId") String ownerId);

    /** 删除场景分组时把衣物从分组里摘出来（衣物是资产，不随分组删除） */
    @Update("""
            UPDATE wardrobe_item SET room_id = NULL, updated_at = CURRENT_TIMESTAMP
            WHERE room_id = #{roomId} AND owner_type = #{ownerType} AND owner_id = #{ownerId}
            """)
    int clearRoom(@Param("roomId") Long roomId, @Param("ownerType") String ownerType,
                  @Param("ownerId") String ownerId);

    /** 订单入库幂等去重：同一 order_item 只允许入库一次 */
    @Select("SELECT COUNT(*) FROM wardrobe_item WHERE order_item_id = #{orderItemId}")
    int countByOrderItemId(Long orderItemId);

    /** 批量查已入库的 order_item_id（消除入库流程的 N+1） */
    @Select("""
            <script>
            SELECT DISTINCT order_item_id FROM wardrobe_item WHERE order_item_id IN
            <foreach collection="orderItemIds" item="oid" open="(" separator="," close=")">#{oid}</foreach>
            </script>
            """)
    List<Long> findImportedOrderItemIds(@Param("orderItemIds") List<Long> orderItemIds);

    @Select("SELECT COUNT(*) FROM wardrobe_item WHERE owner_type = #{ownerType} AND owner_id = #{ownerId}")
    int countByOwner(@Param("ownerType") String ownerType, @Param("ownerId") String ownerId);

    /* ---------------- FR-6 批量操作 ---------------- */

    @Update("""
            <script>
            UPDATE wardrobe_item SET room_id = #{roomId}, updated_at = CURRENT_TIMESTAMP
            WHERE owner_type = #{ownerType} AND owner_id = #{ownerId} AND id IN
            <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    int moveOwned(@Param("ids") List<Long> ids, @Param("roomId") Long roomId,
                  @Param("ownerType") String ownerType, @Param("ownerId") String ownerId);

    @Update("""
            <script>
            UPDATE wardrobe_item SET status = 'RETIRED', updated_at = CURRENT_TIMESTAMP
            WHERE owner_type = #{ownerType} AND owner_id = #{ownerId} AND id IN
            <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    int retireOwned(@Param("ids") List<Long> ids, @Param("ownerType") String ownerType,
                    @Param("ownerId") String ownerId);

    @Delete("""
            <script>
            DELETE FROM wardrobe_item
            WHERE owner_type = #{ownerType} AND owner_id = #{ownerId} AND id IN
            <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    int deleteOwnedByIds(@Param("ids") List<Long> ids, @Param("ownerType") String ownerType,
                         @Param("ownerId") String ownerId);

    /** 删除分组时迁移到默认分组（FR-6） */
    @Update("""
            UPDATE wardrobe_item SET room_id = #{toRoomId}, updated_at = CURRENT_TIMESTAMP
            WHERE room_id = #{fromRoomId} AND owner_type = #{ownerType} AND owner_id = #{ownerId}
            """)
    int moveRoom(@Param("fromRoomId") Long fromRoomId, @Param("toRoomId") Long toRoomId,
                 @Param("ownerType") String ownerType, @Param("ownerId") String ownerId);

    /** 统计分组内衣物数量，用于删除确认文案 */
    @Select("SELECT COUNT(*) FROM wardrobe_item WHERE room_id = #{roomId} AND owner_type = #{ownerType} AND owner_id = #{ownerId}")
    int countByRoom(@Param("roomId") Long roomId, @Param("ownerType") String ownerType,
                    @Param("ownerId") String ownerId);

    /** 穿着记录写入时累加冗余次数（cost-per-wear 用） */
    @Update("UPDATE wardrobe_item SET wear_count = wear_count + 1, updated_at = CURRENT_TIMESTAMP WHERE id = #{id}")
    int incrementWearCount(Long id);
}
