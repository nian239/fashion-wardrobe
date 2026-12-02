package com.example.fashion.wardrobe.repository;

import com.example.fashion.wardrobe.domain.WardrobeRoom;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 场景分组（原"房间"）：通勤 / 约会 / 度假。owner 固定 USER，游客不再建房。
 */
@Mapper
public interface WardrobeRoomMapper {

    @Select("""
            SELECT r.*, (SELECT COUNT(*) FROM wardrobe_item i WHERE i.room_id = r.id) AS item_count
            FROM wardrobe_room r
            WHERE r.owner_type = #{ownerType} AND r.owner_id = #{ownerId}
            ORDER BY r.sort_no ASC, r.id ASC
            """)
    List<WardrobeRoom> listByOwner(@Param("ownerType") String ownerType, @Param("ownerId") String ownerId);

    @Select("SELECT * FROM wardrobe_room WHERE id = #{id}")
    WardrobeRoom findById(Long id);

    @Select("SELECT COALESCE(MAX(sort_no), 0) FROM wardrobe_room WHERE owner_type = #{ownerType} AND owner_id = #{ownerId}")
    int maxSortNo(@Param("ownerType") String ownerType, @Param("ownerId") String ownerId);

    @Insert("""
            INSERT INTO wardrobe_room (owner_type, owner_id, room_name, style_tag_id, cover_url, sort_no, created_at)
            VALUES (#{ownerType}, #{ownerId}, #{roomName}, #{styleTagId}, #{coverUrl}, #{sortNo}, CURRENT_TIMESTAMP)
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(WardrobeRoom room);

    @Update("""
            UPDATE wardrobe_room SET room_name = #{roomName}, style_tag_id = #{styleTagId},
                   cover_url = #{coverUrl}, sort_no = #{sortNo}
            WHERE id = #{id} AND owner_type = #{ownerType} AND owner_id = #{ownerId}
            """)
    int updateOwned(WardrobeRoom room);

    @Delete("DELETE FROM wardrobe_room WHERE id = #{id} AND owner_type = #{ownerType} AND owner_id = #{ownerId}")
    int deleteOwned(@Param("id") Long id, @Param("ownerType") String ownerType, @Param("ownerId") String ownerId);

    @Delete("DELETE FROM wardrobe_room WHERE owner_type = #{ownerType} AND owner_id = #{ownerId}")
    int deleteByOwner(@Param("ownerType") String ownerType, @Param("ownerId") String ownerId);
}
