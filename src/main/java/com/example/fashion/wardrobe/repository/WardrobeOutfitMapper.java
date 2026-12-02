package com.example.fashion.wardrobe.repository;

import com.example.fashion.wardrobe.domain.WardrobeOutfit;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface WardrobeOutfitMapper {

    @Insert("""
            INSERT INTO wardrobe_outfit (owner_type, owner_id, room_id, top_item_id, bottom_item_id,
                                         dress_item_id, shoes_item_id, bag_item_id,
                                         accessory_item_ids, outfit_name, preview_url, created_at)
            VALUES (#{ownerType}, #{ownerId}, #{roomId}, #{topItemId}, #{bottomItemId},
                    #{dressItemId}, #{shoesItemId}, #{bagItemId},
                    #{accessoryItemIds}, #{outfitName}, #{previewUrl}, CURRENT_TIMESTAMP)
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(WardrobeOutfit outfit);

    /** 我的全部搭配（不再按 roomId 查询，roomId 只是场景标签） */
    @Select("SELECT * FROM wardrobe_outfit WHERE owner_type = #{ownerType} AND owner_id = #{ownerId} ORDER BY id DESC")
    List<WardrobeOutfit> listByOwner(@Param("ownerType") String ownerType, @Param("ownerId") String ownerId);

    @Select("SELECT * FROM wardrobe_outfit WHERE id = #{id}")
    WardrobeOutfit findById(Long id);

    /** 批量取搭配（消除榜单装配的 N+1） */
    @Select("""
            <script>
            SELECT * FROM wardrobe_outfit WHERE id IN
            <foreach collection="ids" item="oid" open="(" separator="," close=")">#{oid}</foreach>
            </script>
            """)
    List<WardrobeOutfit> findByIds(@Param("ids") List<Long> ids);

    @Delete("DELETE FROM wardrobe_outfit WHERE id = #{id} AND owner_type = #{ownerType} AND owner_id = #{ownerId}")
    int deleteOwned(@Param("id") Long id, @Param("ownerType") String ownerType, @Param("ownerId") String ownerId);

    @Delete("DELETE FROM wardrobe_outfit WHERE owner_type = #{ownerType} AND owner_id = #{ownerId}")
    int deleteByOwner(@Param("ownerType") String ownerType, @Param("ownerId") String ownerId);

    /** 删除场景分组时把搭配的场景标签置空（搭配本身保留） */
    @Update("""
            UPDATE wardrobe_outfit SET room_id = NULL
            WHERE room_id = #{roomId} AND owner_type = #{ownerType} AND owner_id = #{ownerId}
            """)
    int clearRoom(@Param("roomId") Long roomId, @Param("ownerType") String ownerType,
                  @Param("ownerId") String ownerId);

    @Select("SELECT COUNT(*) FROM wardrobe_outfit WHERE owner_type = #{ownerType} AND owner_id = #{ownerId}")
    int countByOwner(@Param("ownerType") String ownerType, @Param("ownerId") String ownerId);
}
