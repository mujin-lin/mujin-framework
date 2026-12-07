package com.mujin.document.auto;

import com.mujin.document.configuration.DocumentProperties;
import com.mujin.document.constants.DocumentConfigurationConstants;
import com.mujin.document.controller.DocumentController;
import com.mujin.document.service.CodeExampleGenerator;
import com.mujin.document.service.OpenApiParserService;
import com.mujin.document.service.PdfExportService;
import com.mujin.document.service.impl.PdfBoxPdfExportService;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.servers.Server;
import lombok.extern.slf4j.Slf4j;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.ArrayList;
import java.util.List;

/**
 * 接口文档自动装配
 * <p>
 * 功能：
 * <ul>
 *   <li>启用 OpenAPI 3 文档生成（基于 springdoc 2.7，扫描整个应用上下文）</li>
 *   <li>配置 Swagger UI 自定义页面</li>
 *   <li>支持多模块分组（仅在用户显式配置时生效）</li>
 *   <li>提供 PDF 导出服务（基于 Apache PDFBox 3.x）</li>
 *   <li>提供文档控制器</li>
 * </ul>
 *
 * <p>插件化原则：本模块默认关闭（{@code mujin.web.config.document.enabled=false}），
 * 业务方需在 application.yml 显式启用。</p>
 *
 * @author mujin
 * @date 2026/08/16
 */
@Slf4j
@Configuration
@EnableConfigurationProperties(DocumentProperties.class)
@ConditionalOnProperty(prefix = DocumentConfigurationConstants.MJ_DOCUMENT_CONFIG_KEY, name = "enabled", matchIfMissing = false)
public class DocumentAutoConfiguration implements WebMvcConfigurer {

    private final DocumentProperties properties;

    public DocumentAutoConfiguration(DocumentProperties properties) {
        this.properties = properties;
    }

    /**
     * 配置文档入口页（Swagger UI 自定义页面）
     * <p>
     * springdoc 的 Swagger UI 实际由 {@code /swagger-ui/index.html} 提供，
     * 这里仅将配置的入口路径（默认 {@code /doc.html}）重定向到该地址，
     * 不再注册指向 webjar 的静态资源映射（swagger-ui webjar 中不存在 doc.html，
     * 错误映射会在 Spring 6.1+ 抛出 NoResourceFoundException）。
     *
     * @param registry Spring MVC 视图控制器注册器
     * @date 2026/12/07
     */
    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        DocumentProperties.SwaggerUi swaggerUi = properties.getSwaggerUi();
        if (swaggerUi != null && swaggerUi.isEnabled()) {
            registry.addRedirectViewController(swaggerUi.getPath(), "/swagger-ui/index.html");
        }
    }

    /**
     * OpenAPI 基础配置（Info / Contact / License / Server）
     *
     * @return OpenAPI 实例
     * @date 2026/08/16
     */
    @Bean
    @ConditionalOnMissingBean
    public OpenAPI openAPI() {
        Info info = new Info()
                .title(properties.getTitle())
                .version(properties.getVersion())
                .description(properties.getDescription())
                .termsOfService(properties.getTermsOfServiceUrl())
                .contact(new Contact()
                        .name(properties.getContact().getName())
                        .email(properties.getContact().getEmail())
                        .url(properties.getContact().getUrl()))
                .license(new License()
                        .name(properties.getLicense().getName())
                        .url(properties.getLicense().getUrl()));

        OpenAPI openAPI = new OpenAPI().info(info);

        Server server = new Server()
                .url("/")
                .description("Default server");
        openAPI.addServersItem(server);

        return openAPI;
    }

    /**
     * 多模块分组配置
     * <p>
     * 始终注册（未配置 {@code groups[]} 时返回空列表，springdoc 自动使用默认
     * {@code default} group 扫描整个 Spring 应用上下文，第三方包的 @RestController 自动被扫描）。
     * 不使用 {@code @ConditionalOnProperty(name = "groups")}：YAML 列表在 Environment 中
     * 会被展平为 {@code groups[0].name} 等索引 key，{@code groups} 本身不存在，
     * 条件注解永远无法匹配。
     * <p>
     * 每个分组默认排除 {@code com.mujin.document.controller} 包，
     * 避免文档模块自身的接口（{@code /api-docs/*}）被暴露到 API 文档中。
     *
     * @return List<GroupedOpenApi> 分组列表（未配置时为空列表）
     * @date 2026/08/16
     */
    @Bean
    @ConditionalOnMissingBean(name = "groupedOpenApis")
    public List<GroupedOpenApi> groupedOpenApis() {
        List<GroupedOpenApi> apis = new ArrayList<>();
        if (properties.getGroups() == null || properties.getGroups().isEmpty()) {
            return apis;
        }

        for (DocumentProperties.GroupConfig group : properties.getGroups()) {
            GroupedOpenApi.Builder builder = GroupedOpenApi.builder()
                    .group(group.getName())
                    .displayName(group.getDisplayName())
                    // 默认排除文档模块自身的 Controller 包，防止 /api-docs/* 接口进入 API 文档
                    .packagesToExclude(DocumentController.class.getPackageName());

            // 仅在用户显式配置 packagesToScan / pathsToMatch 时才设置过滤条件，
            // 否则由 springdoc 自动扫描整个应用上下文（包括第三方包）。
            if (group.getPackagesToScan() != null && !group.getPackagesToScan().isEmpty()) {
                builder.packagesToScan(group.getPackagesToScan().toArray(new String[0]));
            }
            if (group.getPathsToMatch() != null && !group.getPathsToMatch().isEmpty()) {
                builder.pathsToMatch(group.getPathsToMatch().toArray(new String[0]));
            }
            if (group.getPathsToExclude() != null && !group.getPathsToExclude().isEmpty()) {
                builder.pathsToExclude(group.getPathsToExclude().toArray(new String[0]));
            }

            apis.add(builder.build());
        }
        return apis;
    }

    /**
     * OpenAPI 解析服务
     *
     * @param mergedOpenApi   OpenAPI 根实例（springdoc 自动装配）
     * @param groupedOpenApis 分组 OpenAPI 配置列表（可选，可为空）
     * @return OpenApiParserService
     * @date 2026/08/16
     */
    @Bean
    @ConditionalOnMissingBean
    public OpenApiParserService openApiParserService(OpenAPI mergedOpenApi,
                                                      List<GroupedOpenApi> groupedOpenApis) {
        return new OpenApiParserService(mergedOpenApi, groupedOpenApis, properties);
    }

    /**
     * 代码示例生成器
     *
     * @return CodeExampleGenerator
     * @date 2026/08/16
     */
    @Bean
    @ConditionalOnMissingBean
    public CodeExampleGenerator codeExampleGenerator() {
        return new CodeExampleGenerator();
    }

    /**
     * PDF 导出服务（基于 Apache PDFBox 3.x）
     *
     * @return PdfExportService
     * @date 2026/08/16
     */
    @Bean
    @ConditionalOnMissingBean
    public PdfExportService pdfExportService() {
        return new PdfBoxPdfExportService(properties);
    }

    /**
     * 文档控制器
     *
     * @param parserService        OpenAPI 解析服务
     * @param pdfExportService     PDF 导出服务
     * @param codeExampleGenerator 代码示例生成器
     * @param groupedOpenApis      分组 OpenAPI 列表（可为空，springdoc 未启用分组时为空列表）
     * @return DocumentController
     * @date 2026/08/16
     */
    @Bean
    @ConditionalOnMissingBean
    public DocumentController documentController(OpenApiParserService parserService,
                                                  PdfExportService pdfExportService,
                                                  CodeExampleGenerator codeExampleGenerator,
                                                  List<GroupedOpenApi> groupedOpenApis) {
        return new DocumentController(parserService, pdfExportService, codeExampleGenerator, groupedOpenApis);
    }
}
