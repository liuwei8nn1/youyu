package com.youyu.user.interfaces.converter;

import com.youyu.user.domain.model.Merchant;
import com.youyu.user.interfaces.vo.MerchantVO;
import com.youyu.user.interfaces.vo.ShopVO;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/**
 * Merchant 视图转换器
 */
@Mapper
public interface MerchantConverter {

    MerchantConverter INSTANCE = Mappers.getMapper(MerchantConverter.class);

    /** B 端商户视图（含联系人等经营信息） */
    MerchantVO toVO(Merchant merchant);

    /**
     * C 端店铺视图
     * <p>
     * 不用 {@code @Mapping(ignore = true)} 逐个排除——{@link ShopVO} 里根本没有
     * contactName / contactPhone 字段，MapStruct 会直接编译报错。
     * 想让经营信息泄漏到 C 端，光删 ignore 是不够的，必须先往 ShopVO 加字段。
     */
    ShopVO toShop(Merchant merchant);
}
