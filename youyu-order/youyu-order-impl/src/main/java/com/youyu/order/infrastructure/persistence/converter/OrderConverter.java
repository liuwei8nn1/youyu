package com.youyu.order.infrastructure.persistence.converter;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.youyu.order.domain.model.Order;
import com.youyu.order.domain.model.ShippingAddress;
import com.youyu.order.infrastructure.persistence.entity.OrderDO;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/**
 * 订单 DO ↔ 领域模型转换器
 * <p>
 * 两个方向都手写：
 * <ul>
 *   <li>DO → 领域对象：{@link Order} 只有 getter、没有 setter，MapStruct 会静默跳过
 *       写不进去的属性；统一走 {@link Order#restore}，字段增删能暴露在编译期</li>
 *   <li>领域对象 → DO：收货地址是值对象，落库要压成 {@code receiver_info} JSON 快照，
 *       MapStruct 表达不了这层结构转换</li>
 * </ul>
 */
@Mapper
public interface OrderConverter {

    OrderConverter INSTANCE = Mappers.getMapper(OrderConverter.class);

    /**
     * DO 转领域对象
     */
    default Order toAggregate(OrderDO orderDO) {
        if (orderDO == null) {
            return null;
        }
        Order order = Order.restore(
                orderDO.getId(),
                orderDO.getOrderNo(),
                orderDO.getUserId(),
                orderDO.getProductId(),
                orderDO.getProductName(),
                orderDO.getProductPrice(),
                orderDO.getMerchantId(),
                orderDO.getQuantity(),
                orderDO.getAmount(),
                orderDO.getOrderType(),
                orderDO.getActivityId(),
                orderDO.getPayExpireTime(),
                orderDO.getStatus(),
                orderDO.getPayChannel(),
                orderDO.getPayNo(),
                orderDO.getPayTime(),
                orderDO.getCreateTime(),
                orderDO.getUpdateTime()
        );
        order.setShippingAddress(toShippingAddress(orderDO.getReceiverInfo()));
        return order;
    }

    /**
     * 领域对象转 DO
     */
    default OrderDO toDO(Order order) {
        if (order == null) {
            return null;
        }
        OrderDO orderDO = new OrderDO();
        orderDO.setId(order.getId());
        orderDO.setOrderNo(order.getOrderNo());
        orderDO.setMerchantId(order.getMerchantId());
        orderDO.setUserId(order.getUserId());
        orderDO.setProductId(order.getProductId());
        orderDO.setProductName(order.getProductName());
        orderDO.setProductPrice(order.getProductPrice());
        orderDO.setQuantity(order.getQuantity());
        orderDO.setAmount(order.getAmount());
        orderDO.setOrderType(order.getOrderType());
        orderDO.setActivityId(order.getActivityId());
        orderDO.setPayExpireTime(order.getPayExpireTime());
        orderDO.setStatus(order.getStatus());
        orderDO.setPayChannel(order.getPayChannel());
        orderDO.setPayNo(order.getPayNo());
        orderDO.setPayTime(order.getPayTime());
        orderDO.setReceiverInfo(toReceiverInfo(order.getShippingAddress()));
        return orderDO;
    }

    /**
     * 收货信息值对象压成 JSON 快照
     * <p>
     * 显式逐字段写，不用 {@code JSON.toJSONString(address)}：值对象带
     * {@code getFullAddress()} 之类的派生 getter，直接序列化会把派生字段也写进快照。
     */
    private String toReceiverInfo(ShippingAddress address) {
        if (address == null) {
            return null;
        }
        JSONObject json = new JSONObject();
        json.put("receiverName", address.getReceiverName());
        json.put("receiverPhone", address.getReceiverPhone());
        json.put("province", address.getProvince());
        json.put("city", address.getCity());
        json.put("district", address.getDistrict());
        json.put("detailAddress", address.getDetailAddress());
        json.put("zipCode", address.getZipCode());
        return json.toJSONString();
    }

    /**
     * 收货信息 JSON 快照还原为值对象
     */
    private ShippingAddress toShippingAddress(String receiverInfo) {
        if (receiverInfo == null || receiverInfo.isBlank()) {
            return null;
        }
        JSONObject json = JSON.parseObject(receiverInfo);
        return ShippingAddress.create(
                json.getString("receiverName"),
                json.getString("receiverPhone"),
                json.getString("province"),
                json.getString("city"),
                json.getString("district"),
                json.getString("detailAddress"),
                json.getString("zipCode")
        );
    }
}
