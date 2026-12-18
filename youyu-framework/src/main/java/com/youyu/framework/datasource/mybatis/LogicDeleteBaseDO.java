package com.youyu.framework.datasource.mybatis;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableLogic;
import lombok.Getter;
import lombok.Setter;

/**
 * 支持逻辑删除的数据对象基类
 * <p>
 * 使用 deleteTime 时间戳字段实现逻辑删除：
 * - 0: 未删除（有效数据）
 * - 非0: 已删除（值为删除时的秒级时间戳）
 * <p>
 * <b>为什么不用 NULL 表示未删除</b>：唯一索引里 NULL 之间互不相等，
 * {@code UNIQUE(field, delete_time)} 在 delete_time 为 NULL 时挡不住重复行，
 * 「删除后可重用编码」这个设计会退化成「活着也能重复」。
 * 用 0 作哨兵值，唯一索引才真正生效：活着最多一行，删掉的行带各自的时间戳，互不冲突。
 * <p>
 * 数据库索引建议：
 * - 对于有唯一约束的字段，创建联合唯一索引：UNIQUE(field, delete_time)
 * - 示例：ALTER TABLE yy_sys_role ADD UNIQUE INDEX uk_role_code_delete_time (role_code, delete_time);
 *
 * @author LiuWei
 * @since 2026/4/23
 */
@Getter
@Setter
public abstract class LogicDeleteBaseDO extends BaseDO {

    /**
     * 逻辑删除时间戳（秒级）
     * <ul>
     *   <li>0: 未删除（有效数据）</li>
     *   <li>非0: 已删除（值为删除时的秒级时间戳）</li>
     * </ul>
     * <p>
     * 注意：
     * 1. 此字段不使用自动填充，由 MyBatis-Plus 在删除时自动设置
     * 2. 数据库字段必须是 {@code BIGINT NOT NULL DEFAULT 0}，不要留 NULL
     * 3. 对于有唯一约束的字段，需创建联合唯一索引 (field, delete_time)
     */
    // EXTRACT(EPOCH ...) 返回带小数的 numeric，PG 的 CAST 到 BIGINT 按四舍五入处理（最多差 1 秒，对秒级哨兵值无影响），无需再套 FLOOR
    @TableLogic(value = "0", delval = "CAST(EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) AS BIGINT)")
    @TableField
    private Long deleteTime;

    // ==================== 字段常量定义 ====================
    public static final String DELETE_TIME = "delete_time";
}
