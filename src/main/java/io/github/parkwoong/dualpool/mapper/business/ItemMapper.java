package io.github.parkwoong.dualpool.mapper.business;

import io.github.parkwoong.dualpool.Item;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

public interface ItemMapper {
    @Select("SELECT id, name FROM sample_item WHERE id = #{id}")
    @Options(timeout = 2)
    Item findById(@Param("id") long id);
}
