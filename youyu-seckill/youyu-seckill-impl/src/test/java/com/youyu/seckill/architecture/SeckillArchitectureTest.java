package com.youyu.seckill.architecture;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.base.DescribedPredicate.not;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * 秒杀服务分层守卫：领域层不得反向依赖基础设施层。
 * <p>
 * 依赖方向一旦反过来（domain 直接 new 一个 Mapper / Feign 客户端），
 * 领域规则就再也无法脱离 Spring 与外部服务单独测试。
 * <p>
 * 唯一豁免 {@code infrastructure.metrics}：指标是横切关注点，领域层打点与调用 SLF4J 同类，
 * 不会拖入持久化或远程调用；其余 infrastructure 子包（persistence / messaging / external）仍严格禁止。
 */
class SeckillArchitectureTest {

    @Test
    @DisplayName("domain 不得依赖 infrastructure（指标包除外）")
    void domainMustNotDependOnInfrastructure() {
        JavaClasses classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("com.youyu.seckill");

        ArchRule rule = noClasses()
                .that().resideInAPackage("..domain..")
                .should().dependOnClassesThat(
                        resideInAPackage("..infrastructure..")
                                .and(not(resideInAPackage("..infrastructure.metrics.."))));

        rule.check(classes);
    }
}
