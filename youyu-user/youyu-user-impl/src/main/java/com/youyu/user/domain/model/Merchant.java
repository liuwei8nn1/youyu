package com.youyu.user.domain.model;

import com.youyu.common.i18n.I18N;
import com.youyu.framework.datasource.mybatis.BaseDO;
import com.youyu.user.api.constant.UserI18nKey;
import lombok.Getter;
import lombok.Setter;

import java.io.Serial;
import java.io.Serializable;

/**
 * 商户领域模型（入驻平台的商家）
 * <p>
 * 商户是平台上的独立经营主体：拥有自己的员工、部门树与商品，
 * 一个商品只能属于一个商户（淘宝式模型）。
 * <p>
 * 商户自身的数据表是全局的（平台运营需要管理所有商户），
 * 因此不参与 {@code merchant_id} 自动隔离，改由应用层按调用者身份控制。
 */
@Getter
@Setter
public class Merchant extends BaseDO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 商户名称（店铺名） */
    private String merchantName;

    /** 商户编码（唯一） */
    private String merchantCode;

    /** 店铺Logo URL */
    private String logo;

    /** 店铺横幅 URL */
    private String banner;

    /** 店铺简介 */
    private String description;

    /** 联系人 */
    private String contactName;

    /** 联系电话 */
    private String contactPhone;

    /** 状态: 0-停业, 1-营业 */
    private Integer status;

    /**
     * 乐观锁版本号（持久化层维护）
     * <p>只用于「商户资料是否已被他人改过」的判定，不参与业务规则。
     */
    private Integer version;

    /**
     * 创建商户
     */
    public static Merchant create(String merchantName, String merchantCode, String description,
                                  String contactName, String contactPhone) {
        if (merchantName == null || merchantName.trim().isEmpty()) {
            throw new IllegalArgumentException(I18N.msg(UserI18nKey.MERCHANT_NAME_REQUIRED));
        }
        if (merchantCode == null || merchantCode.trim().isEmpty()) {
            throw new IllegalArgumentException(I18N.msg(UserI18nKey.MERCHANT_CODE_REQUIRED));
        }

        Merchant merchant = new Merchant();
        merchant.merchantName = merchantName;
        merchant.merchantCode = merchantCode;
        merchant.description = description;
        merchant.contactName = contactName;
        merchant.contactPhone = contactPhone;
        merchant.status = 1; // 默认营业
        merchant.initTime(java.time.LocalDateTime.now());
        return merchant;
    }

    /**
     * 更新商户资料
     */
    public void updateInfo(String merchantName, String logo, String banner, String description,
                            String contactName, String contactPhone, Integer status) {
        if (merchantName != null && !merchantName.trim().isEmpty()) {
            this.merchantName = merchantName;
        }
        this.logo = logo;
        this.banner = banner;
        this.description = description;
        this.contactName = contactName;
        this.contactPhone = contactPhone;
        if (status != null) {
            this.status = status;
        }
    }

    /**
     * 是否营业中
     */
    public boolean isOpen() {
        return Integer.valueOf(1).equals(status);
    }
}
