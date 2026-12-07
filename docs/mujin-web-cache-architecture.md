# mujin-web-cache 架构与使用说明

> 基于 Spring Boot Cache + Redis + 本地 `Caffeine` 的缓存增强模块。
> 通过 `@EnableCacheCustomizer` 注解式注入自定义 `cacheName` / TTL / KeyPrefix / Serializer，
> 支持 SIMPLE / REDIS / MIX / TWO_LEVEL 四种模式。

---

## 1. 模块定位

`mujin-web-cache` 不是简单的 `@Cacheable` 封装，而是：

1. **按 cacheName 精细控制 TTL / KeyPrefix / Serializer** —— 通过统一的 `SimpleCacheNameCaching` 接口
2. **支持运行时创建未声明的 cacheName** —— `allowRuntimeCreation` 开关
3. **SIMPLE 模式基于 `Caffeine`** —— 高性能本地缓存（`expireAfterWrite` 按写入过期），无需 Redis
4. **TWO_LEVEL 模式提供两级缓存** —— Caffeine 作为 L1、Redis 作为 L2，跨节点失效通过 Redis Pub/Sub 广播通知
5. **提供 `RedisLoginUserManager` 实现** —— 直接基于 `RedisCacheManager` 的登录用户缓存

---

## 2. 包结构

```
com.mujin.cache/
├── annotations/         EnableCacheCustomizer
├── caching/             CacheManagerCacheNameCaching / SimpleCacheNameCaching（统一配置接口）
├── configuration/       （继承 Spring Cache 标准配置）
├── customizer/          CacheManagerBuilderCustomizer
├── enums/               CacheManagerEnum（SIMPLE / REDIS / MIX / TWO_LEVEL）
├── manager/             SimpleLocalCacheManager / TwoLevelCache / TwoLevelCacheManager / RedisLoginUserManager
├── register/            CacheCustomizerRegistry
├── scan/                CacheNamePropertiesScanner（统一扫描器）/ AbstractCacheNamePropertiesScanner
├── serializer/          CustomerJackson2JsonRedisSerializer
└── CacheManagerAutoConfiguration.java
```

---

## 3. 启用方式

### 3.1 引入依赖

```xml
<dependency>
    <groupId>com.mujin.boot</groupId>
    <artifactId>mujin-web-cache</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-data-redis</artifactId>
</dependency>
```

### 3.2 启动类注解

```java
@SpringBootApplication
@EnableCacheCustomizer(
    basePackages = "com.example.app.cache",      // 扫描自定义 cacheName 配置
    cacheType = CacheManagerEnum.REDIS,           // SIMPLE / REDIS / MIX
    allowRuntimeCreation = true                   // 允许运行时创建未声明的 cacheName
)
public class Application { }
```

> `@EnableCacheCustomizer` 已经包含 `@EnableCaching`，**无需**再添加。

### 3.3 application.yml 配置

```yaml
mujin:
  web:
    config:
      cache:
        enabled: true                                # 必填，模块总开关（旧开关 mujin.cache.enabled 已废弃，不再兼容）
        type: REDIS                                  # SIMPLE / REDIS / MIX / TWO_LEVEL
        cache-names: userCache, orderCache           # 预声明的缓存名
        caffeine:
          time-to-live: 15m                          # 本地缓存默认 TTL（未配置 900s）
          key-prefix: "demo:"                        # 缓存 key 前缀
          cache-null-values: false                   # 是否缓存 null
        redis:
          time-to-live: 10m                          # 默认 TTL（Duration 格式）
          key-prefix: "demo:"                        # 缓存 key 前缀
          use-key-prefix: true
          cache-null-values: false                   # 是否缓存 null
          enable-statistics: false                   # 是否开启统计
```

> **旧配置兼容**：`spring.cache.type` / `spring.cache.cache-names` / `spring.cache.caffeine.*` /
> `spring.cache.redis.*` 仍可通过兼容层生效（新前缀显式配置优先）；旧配置项已在 IDE 中标记
> 建议迁移，未来版本将移除兼容层。**装配开关不兼容**：`mujin.cache.enabled` 必须迁移为
> `mujin.web.config.cache.enabled`。

---

## 4. 自定义 cacheName 配置

实现统一的 `SimpleCacheNameCaching` 接口（SIMPLE / REDIS / TWO_LEVEL 三种模式共用），
除 `cacheNames()` 外均为 default 方法，返回 null 时使用框架默认值：

```java
@Component
public class UserCacheConfig implements SimpleCacheNameCaching {

    @Override
    public List<CacheNameProperties> cacheNames() {
        // 按缓存名声明过期时间与 value 类型
        return List.of(
                // 未声明 valueType：value 序列化带 @class 类型信息（默认，支持多态缓存）
                new CacheNameProperties("configCache", Duration.ofHours(1)),
                // 声明 valueType：value 使用纯 JSON 序列化（无 @class 字段、与类全名无关、体积更小），
                // 反序列化按声明的类型还原；要求同一缓存空间内 value 类型一致
                new CacheNameProperties("userCache", Duration.ofMinutes(30), UserDTO.class)
        );
    }

    @Override
    public String cachePrefix() {
        return "user:";                           // 可选：覆盖默认命名空间（默认 cache:<appName>:）
    }

    @Override
    public RedisSerializer<String> keySerializer() {
        return RedisSerializer.string();          // 可选：默认字符串序列化
    }

    @Override
    public RedisSerializer<?> valueSerializer() {
        return RedisSerializer.json();            // 可选：默认 JSON 序列化（按缓存声明 valueType 时按 valueType 反序列化）
    }
}
```

框架会在启动时通过统一的 `CacheNamePropertiesScanner` 扫描 `basePackages` 下所有实现类，
按 `cacheType` 单次扫描注册对应的产物：`CacheManagerBuilderCustomizer`（REDIS / TWO_LEVEL 的
L2 按缓存名配置）、`SimpleLocalCacheManager`（SIMPLE）、`TwoLevelCacheManager`（TWO_LEVEL 的 L1）。
缓存管理器的可选依赖（RedisCacheManager / CacheEvictionPublisher / MujinCacheProperties）
通过 `ObjectProvider` 构造参数由容器按类型注入。

> **basePackages 默认值**：未指定时仅扫描**启动类所在包**；若缓存配置类位于其他模块/包
> （如 `com.example.service.cache`），必须显式指定 `basePackages`（通常是业务根包），
> 否则配置不生效，未预置的缓存名将走运行时创建逻辑。

> **valueType 说明**：JSON 载荷本身不含类型信息，反序列化的类型必须来自载荷（`@class`）、
> 调用方上下文或外部声明三者之一；`@Cacheable` 命中路径没有类型上下文，因此未声明
> `valueType` 时默认走 `@class` 方案。

---

## 5. 四种缓存模式对比

| 模式 | 适用场景 | 实现 |
| --- | --- | --- |
| `SIMPLE` | 单机本地缓存、临时缓存 | `Caffeine` + `SimpleLocalCacheManager` |
| `REDIS` | 分布式缓存、跨实例共享 | `RedisCacheManager`（框架增强版） |
| `MIX` | 一级本地 + 二级 Redis 兜底 | 两级缓存（业务自定义） |
| `TWO_LEVEL` | 读多写少、跨节点一致的两级缓存 | `TwoLevelCache` + `TwoLevelCacheManager`（L1=Caffeine，L2=Redis，Redis Pub/Sub 广播失效） |

### 5.2 跨节点失效广播语义

| 操作 | 广播 | 说明 |
| --- | --- | --- |
| 业务写入 `put`（`@CachePut` / 业务显式写入） | 是 | 数据变更，其他节点需清除 L1 副本 |
| 删除 `evict` / `evictIfPresent`（存在时） | 是 | 数据删除，其他节点需清除 L1 副本 |
| 清空 `clear` / `invalidate`（存在条目时） | 是 | 全量失效（key 为空） |
| 未命中回填（`@Cacheable` miss → `get(key, loader)`） | 否 | 写入的是刚加载的最新值，广播只会无辜清除其他节点 L1 并放大消息量，跨节点一致性由 L2 TTL 兜底 |
| `putIfAbsent` 首次写入（防击穿） | 否 | 同回填语义 |

监听器通过消息中的 `originId` 过滤本节点自身发布的消息（本地操作已完成，无需重复清除）。

### 5.1 缓存命名空间与 primary 规则

所有模式的物理缓存 key 命名空间统一为 `cache:${spring.application.name}:<cacheName>:<key>`：

- **Redis**：`mujin.web.config.cache.redis.key-prefix`（默认 `cache:<appName>:`）+ `computePrefixWith` 拼接；注解式路径未配置 `cachePrefix` 时同样默认 `cache:<appName>:`
- **Caffeine 本地 / TWO_LEVEL 的 L1**：`PrefixedCaffeineCache` 按相同规则拼接物理 key，
  前缀可通过 `mujin.web.config.cache.caffeine.key-prefix` 覆盖；默认过期时间通过
  `mujin.web.config.cache.caffeine.time-to-live` 配置（未配置 900 秒，仅作用于运行时动态创建的缓存；
  按缓存名单独配置的 TTL 优先）
- **业务侧无感知**：`@Cacheable(cacheNames = "xxx")` / `@CacheEvict(cacheNames = "xxx")`
  自动读写并删除 `cache:<appName>:xxx` 缓存空间，无需书写任何前缀

primary 管理器规则（`@EnableCacheCustomizer(cacheType = ...)` 自动调整，无需在注解上指定 cacheManager）：

| cacheType | primary 缓存管理器 |
| --- | --- |
| `TWO_LEVEL` | `twoLevelCacheManager` |
| `MIX` | `cacheManager`（Redis） |
| 其他 | 维持默认（Redis 侧 primary） |

TWO_LEVEL 模式启用说明：`@EnableCacheCustomizer(cacheType = TWO_LEVEL)` 会自动注册启用标记，
`RedisCacheManager`（L2）通过标记 Bean + OR 条件自动创建，**无需**将 `mujin.web.config.cache.type`
（兼容旧前缀 `spring.cache.type`）显式配置为 `REDIS`；
业务侧仍需保证 `mujin.web.config.cache.enabled=true`（旧开关 `mujin.cache.enabled` 已废弃，不再兼容）
且引入 `spring-boot-starter-data-redis` 依赖。
L1 缓存按 `SimpleCacheNameCaching` 声明的 TTL 过期，L2 缓存按 Redis 侧 TTL 过期。

---

## 6. 关键 API

| 类型 | 路径 | 说明 |
| --- | --- | --- |
| 注解 | `com.mujin.cache.annotations.EnableCacheCustomizer` | 启用缓存定制 |
| 接口 | `com.mujin.cache.caching.CacheManagerCacheNameCaching` | 缓存名配置通用接口 |
| 接口 | `com.mujin.cache.caching.SimpleCacheNameCaching` | **统一**的缓存空间配置接口（三种模式共用；Redis 前缀/序列化器为 default 方法，返回 null 使用框架默认） |
| 实现 | `org.springframework.cache.caffeine.CaffeineCache` | 官方本地缓存实现（底层 Caffeine） |
| 实现 | `com.mujin.cache.manager.PrefixedCaffeineCache` | 带命名空间前缀的本地缓存（`cache:<appName>:<name>:<key>`） |
| 实现 | `com.mujin.cache.manager.TwoLevelCache` | 两级缓存实现（L1=Caffeine，L2=Redis） |
| 实现 | `com.mujin.cache.manager.RedisLoginUserManager` | 基于 RedisCacheManager 的登录用户管理 |

---

## 7. 使用示例

### 7.1 在 Service 中使用 `@Cacheable`

```java
@Service
public class UserService {

    @Cacheable(cacheNames = "userCache", key = "#userId")
    public UserDTO getById(Long userId) {
        return userMapper.selectById(userId);
    }

    @CacheEvict(cacheNames = "userCache", key = "#userId")
    public void update(Long userId, UserDTO dto) {
        userMapper.updateById(dto);
    }
}
```

### 7.2 多级缓存配置

```java
// 一级本地缓存（5 秒 TTL，进程内）
@Bean
public CacheManager localCacheManager() {
    SimpleCacheManager mgr = new SimpleCacheManager();
    // ...
    return mgr;
}

// 二级 Redis 缓存（30 分钟 TTL，跨进程）
@Bean
@Primary
public RedisCacheManager redisCacheManager() {
    // ...
}
```

---

## 8. 内置 LoginUserManager

框架基于 RedisCacheManager 提供 `RedisLoginUserManager` 实现，可直接 `@Autowired`：

```java
@Autowired
private LoginUserManager loginUserManager;

public void login() {
    LoginUserModel user = new LoginUserModel(...);
    loginUserManager.setLoginUser(user);
}

public LoginUserModel currentLoginUser() {
    return LoginUserContextHolder.getLoginUser();
}
```

### 8.1 redis 往返优化说明

- **续期（refreshLoginTime）**：仅当剩余 TTL 低于 5 分钟下限阈值时才续期（3 个键），避免每请求 3 次 expire 写放大；普通请求每 token 仅 1 次 TTL 查询
- **批量删除（deleteLoginUserById）**：`MGET` 一次取回全部登录对象 + 批量 `DEL`（原逐条 get+delete 约 5N 次往返）
- **单点登录（setLoginUser）**：旧登录对象的 cacheId/token 已知时直接按对象删除，省一次 token → cacheId 查询

---

## 9. 错误码与异常

- 模块本身不抛业务异常，所有错误透传 Spring Cache 原生异常。
- 配置错误（如 cacheName 重复）会在启动时 `WARN` 日志提示，不阻塞启动。

---

## 10. 测试与扩展

### 10.1 自定义 CacheManager

实现 `CacheManagerBuilderCustomizer` 接口并声明为 `@Bean`，框架会自动调用：

```java
@Bean
public CacheManagerBuilderCustomizer<RedisCacheManager.RedisCacheManagerBuilder> myCustomizer() {
    return builder -> builder.enableStatistics();
}
```

### 10.2 自定义 Serializer

```java
@Component
public class MySerializerConfig implements SimpleCacheNameCaching {
    // ...
}
```

---

## 11. 常见问题

**Q1：为什么要用 `@EnableCacheCustomizer` 而不是 Spring `@EnableCaching`？**  
框架注解内置 `@EnableCaching` + 自动扫描 + 精细 cacheName 控制，是 `@EnableCaching` 的超集。

**Q2：运行时使用未声明的 cacheName 会报错吗？**  
`allowRuntimeCreation=true` 时不会，使用默认配置（全局 TTL / KeyPrefix）创建。  
`allowRuntimeCreation=false` 时会抛 `IllegalArgumentException`。

**Q3：如何切换 SIMPLE / REDIS / MIX？**  
修改 `mujin.web.config.cache.type` 配置（兼容旧前缀 `spring.cache.type`，新前缀显式配置优先）；
`@EnableCacheCustomizer.cacheType` 仅作为默认值，实际以配置的 `type` 为准。
例外：`TWO_LEVEL` 模式无需配置 `mujin.web.config.cache.type=REDIS`，启用标记存在时 RedisCacheManager 自动创建。

**Q4：自定义 cacheName 的优先级？**  
业务 `@Bean` > 框架 `SimpleCacheNameCaching` 实现类 > Spring Boot 默认配置。
