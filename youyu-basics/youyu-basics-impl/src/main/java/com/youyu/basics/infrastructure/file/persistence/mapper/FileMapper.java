package com.youyu.basics.infrastructure.file.persistence.mapper;

import com.youyu.basics.infrastructure.file.persistence.entity.FileDO;
import com.youyu.framework.datasource.mybatis.BaseDao;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 文件 Mapper
 */
@Mapper
public interface FileMapper extends BaseDao<FileDO> {

    /**
     * 查询逻辑删除早于指定时间的记录。
     * <p>
     * 必须走原生 SQL：实体上的 {@code @TableLogic} 会给所有 MP 方法自动追加
     * {@code delete_time = 0}，恰好把要清理的记录排除掉。
     */
    @Select("""
            SELECT t.*
            FROM yy_file t
            WHERE t.delete_time <> 0 AND t.delete_time < #{deleteBefore}
            ORDER BY t.delete_time
            LIMIT #{limit}
            """)
    List<FileDO> selectDeletedBefore(@Param("deleteBefore") long deleteBefore, @Param("limit") int limit);

    /**
     * 统计用户已发布文件占用的总字节数。
     * <p>
     * 走原生 SQL 而不是查出来再求和：容量配额只关心一个数字，
     * 把用户全部文件记录查回应用层求和，文件多了就是一次无谓的大查询。
     * 索引 {@code idx_owner_state_expire(owner_user_id, state, expire_at)} 的前两列正好命中。
     */
    @Select("""
            SELECT COALESCE(SUM(t.file_size), 0)
            FROM yy_file t
            WHERE t.owner_user_id = #{ownerUserId}
              AND t.state = 'PUBLISHED'
              AND t.delete_time = 0
            """)
    long selectPublishedBytes(@Param("ownerUserId") Long ownerUserId);

    /**
     * 物理删除一条记录。
     * <p>
     * 同样必须走原生 SQL：{@code deleteById} 会被 {@code @TableLogic} 拦成逻辑删除，
     * 而 PENDING 垃圾记录没有保留价值，需要真正删掉（否则清理任务永远扫不完）。
     */
    @Delete("""
            DELETE FROM yy_file
            WHERE id = #{id}
            """)
    int deletePhysically(@Param("id") Long id);
}