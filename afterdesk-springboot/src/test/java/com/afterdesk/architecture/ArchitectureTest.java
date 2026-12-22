package com.afterdesk.architecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.library.dependencies.SlicesRuleDefinition;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;

/**
 * 架构卡点（PRD D22 六条规则，T1.2 起生效；规则按包前缀天然渐进——
 * 旧平铺包不含 .domain./.api./modules. 前缀，不会误伤未迁移代码）。
 *
 * 对应 PRD 规则编号：
 *  R1  domain 无框架依赖（不 import Spring / MyBatis）
 *  R2  api 不依赖 adapter 与 mapper
 *  R0  modules 六域之间无环（slices）
 *  R4  platform 不依赖 modules
 *  R5  application 不依赖 Spring Web / servlet
 */
@AnalyzeClasses(packages = "com.afterdesk", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    /** R1：domain 层保持纯函数与领域模型，框架依赖全部留在 application/adapter */
    @ArchTest
    static final ArchRule domain_without_framework = noClasses()
            .that().resideInAPackage("..domain..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "org.springframework..", "org.apache.ibatis..", "com.baomidou..");

    /** R2：api 层只依赖 application 与 domain，不触碰持久化与协议实现 */
    @ArchTest
    static final ArchRule api_not_adapter = noClasses()
            .that().resideInAPackage("..api..")
            .should().dependOnClassesThat().resideInAnyPackage("..adapter..", "..mapper..");

    /** R0：modules 六域之间禁止循环依赖。`(*)..` 让 api/application/domain/adapter 子包与本域同片——
     *  骨架期旧模式 `(*).` 实际匹配 0 类（子包落位后恒空转），#13b 引入 conversation→agent 反向
     *  import 时未拦截即为此漏洞；现规则真实生效，agent→conversation 单向依赖由本规则兜底 */
    @ArchTest
    static final ArchRule modules_free_of_cycles = SlicesRuleDefinition.slices()
            .matching("com.afterdesk.modules.(*)..")
            .should().beFreeOfCycles();

    /** R4：platform 是最底层公共设施，不得反向依赖业务模块 */
    @ArchTest
    static final ArchRule platform_not_modules = noClasses()
            .that().resideInAPackage("com.afterdesk.platform..")
            .should().dependOnClassesThat().resideInAPackage("com.afterdesk.modules..");

    /** R5：application 层不依赖 Spring Web / servlet 类型，Web 输入与传输细节留在 api/adapter */
    @ArchTest
    static final ArchRule application_without_web = noClasses()
            .that().resideInAPackage("..application..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework.web..", "jakarta.servlet..");

    /** 分层约束：api 作为对外契约入口可被 api 与 application 访问（DTO 迁入 api 后 application 直接引用）；application 可被 api 与跨域 application 调用（R3 约定）；domain 只依赖自身（纯净由 R1 兜底）；adapter 实现可被 api/application 装配使用。层定义限定 modules——platform 的 common.api 若被 `..api..` 误命中，application→Pages 的合法依赖会被误拦（ticket #09 实测教训） */
    @ArchTest
    static final ArchRule module_layering = layeredArchitecture().consideringOnlyDependenciesInLayers()
            .layer("api").definedBy("com.afterdesk.modules.(*)..api..")
            .layer("application").definedBy("com.afterdesk.modules.(*)..application..")
            .layer("domain").definedBy("com.afterdesk.modules.(*)..domain..")
            .layer("adapter").definedBy("com.afterdesk.modules.(*)..adapter..")
            .whereLayer("api").mayOnlyBeAccessedByLayers("api", "application")
            .whereLayer("application").mayOnlyBeAccessedByLayers("api", "application")
            .whereLayer("domain").mayOnlyAccessLayers("domain")
            .whereLayer("adapter").mayOnlyBeAccessedByLayers("api", "application", "adapter");
}
