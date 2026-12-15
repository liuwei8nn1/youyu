package com.youyu.seckill.api.constant;

import java.util.HashSet;
import java.util.Set;

import com.youyu.common.exception.GenericErrorCode;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * seckill 域错误码表护栏：码格式 / 唯一性（含与通用码不冲突）/ msgKey / fault / httpStatus。
 */
public class SeckillErrorCodeTest {

    @Test
    public void errorCodeTableIsWellFormed() {
        Set<String> seen = new HashSet<>();
        for (GenericErrorCode code : GenericErrorCode.values()) {
            seen.add(code.code());
        }
        for (SeckillErrorCode code : SeckillErrorCode.values()) {
            String origin = "SeckillErrorCode." + code.name();
            assertNotNull(origin + " code 为空", code.code());
            assertTrue(origin + " code 应为 6 位数字: " + code.code(), code.code().matches("\\d{6}"));
            assertTrue(origin + " code 重复: " + code.code(), seen.add(code.code()));
            assertNotNull(origin + " fault 为空", code.fault());
            assertNotNull(origin + " msgKey 为空", code.msgKey());
            assertFalse(origin + " msgKey 为空白", code.msgKey().isBlank());
            assertFalse(origin + " msgKey 不能是纯数字", code.msgKey().matches("\\d+"));
            assertTrue(origin + " httpStatus 非法: " + code.httpStatus(),
                    code.httpStatus() >= 100 && code.httpStatus() <= 599);
        }
    }
}