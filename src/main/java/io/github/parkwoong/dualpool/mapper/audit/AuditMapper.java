package io.github.parkwoong.dualpool.mapper.audit;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

public interface AuditMapper {
    @Insert("INSERT INTO access_audit (item_id) VALUES (#{itemId})")
    @Options(timeout = 1)
    void insert(@Param("itemId") long itemId);

    @Select("SELECT COUNT(*) FROM access_audit")
    @Options(timeout = 1)
    int count();
}
