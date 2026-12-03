package com.youyu.auth.infrastructure.persistence.entity;

import java.io.Serial;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.youyu.framework.datasource.mybatis.BaseDO;
import lombok.Data;

/**
 * 商户可用菜单数据对象
 * <p>
 * 平台配置的「功能上限」：商户角色只能在这个集合内勾菜单。
 */
@Data
@TableName("yy_merchant_menu")
public class MerchantMenuDO extends BaseDO {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long merchantId;
    private Long menuId;

    public static final String MERCHANT_ID = "merchant_id";
    public static final String MENU_ID = "menu_id";
}
