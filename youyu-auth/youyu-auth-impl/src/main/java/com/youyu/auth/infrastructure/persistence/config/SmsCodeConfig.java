package com.youyu.auth.infrastructure.persistence.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * 短信验证码配置
 * <p>
 * 全部阈值都在这里，改策略改 Nacos 即可，不用发版。默认值按「一个正常用户不会觉得烦、
 * 刷接口的人会立刻被挡住」取值：
 * <ul>
 *   <li>同号 60 秒一条：用户手滑点两次也只收到一条；</li>
 *   <li>同 IP 每小时 20 次：够一栋楼（NAT 出口）的人正常用，脚本刷不动；</li>
 *   <li>同号每天 10 条：控制短信成本；</li>
 *   <li>同号连续错 5 次锁 30 分钟：防暴力猜码（6 位数字，5 次命中概率 5/100 万）。</li>
 * </ul>
 */
@Data
@Component
@ConfigurationProperties(prefix = "youyu.auth.sms")
public class SmsCodeConfig {

    /** 总开关；关闭后发送接口直接拒绝（不是静默成功，避免前端以为发出去了） */
    private boolean enabled = true;

    /** 同一个号的两条验证码最小间隔 */
    private Duration cooldown = Duration.ofSeconds(60);

    /** 同一 IP 的计数窗口 */
    private Duration ipWindow = Duration.ofHours(1);

    /** 同一 IP 在窗口内允许的发送次数 */
    private int ipMax = 20;

    /** 同一个号每天允许的发送次数（按自然日，零点重置） */
    private int dailyMax = 10;

    /** 验证码有效期 */
    private Duration codeTtl = Duration.ofMinutes(5);

    /** 连续校验失败多少次后锁定 */
    private int failLimit = 5;

    /** 失败计数窗口 = 锁定时长（窗口过期自动解锁） */
    private Duration failWindow = Duration.ofMinutes(30);

    /**
     * Mock 短信网关使用的固定验证码
     * <p>
     * 为空时每次随机 6 位数字，并打印在服务端日志里（联调时看日志即可）；
     * 填了就固定用这个值，方便自动化测试 / 前端调试，<b>生产必须留空</b>。
     */
    private String mockFixedCode;
}
