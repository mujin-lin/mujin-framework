# commons-web 架构与使用说明

> Web 通用模块（**可选 Spring 依赖**），提供注解、请求包装、响应模型、登录用户管理、IP 工具等。

---

## 1. 模块定位

`commons-web` 提供 Web 层通用基础设施：

1. **统一响应** —— `ResponseResult<T>` + `ResponseUtils`（success / fail）
2. **注解** —— `@LoginCheck`（登录校验）/ `@AccessLimit`（访问限流）
3. **登录用户管理** —— `LoginUserManager` 接口 + `LoginUserModel` 模型
4. **请求包装** —— `MjHttpRequestWrapper`（可多次读 body）
5. **配置属性** —— `CommonsProperties` / `CorsConfigProperties` / `RequestInfoPrintProperties`

> 该模块**不**包含 Spring 自动装配类，所有 Bean 注册由 `mujin-web-boot-starter` 完成。

---

## 2. 包结构

```
com.mujin.commons.web/
├── annotations/         LoginCheck / AccessLimit
├── configuration/       CommonsProperties / CorsConfigProperties / RequestInfoPrintProperties
├── constants/           RequestConstants / ReflectConstants
├── enums/               CommonsConfigEnum / DataError / RequestClientError
├── handler/             RequestInstance / RequestDealHandler / HttpServletRequestHandler / ServerRequestHandler
├── holder/              LoginUserContextHolder（当前登录用户请求级缓存）
├── manager/             LoginUserManager（接口）
├── model/               LoginUserModel
├── request/             MjHttpRequestWrapper
├── response/            ResponseResult / BaseResponseResult / ResponseUtils
└── utils/               ValidatorUtils / TokenUtil / RequestHeaderFactory / IpUtils
```

---

## 3. 引入依赖

```xml
<dependency>
    <groupId>com.mujin.commons</groupId>
    <artifactId>commons-web</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>
```

> 该模块仅依赖 `commons-lang` 和 Spring Web（可选）。如不需要 Spring 注解与 `HttpServletRequest` 相关类，可仅引入 `commons-lang`。

---

## 4. 统一响应

### 4.1 `ResponseResult<T>`

```java
@Data
public class ResponseResult<T> implements Serializable {
    private int resCode;          // 响应码，0 = 成功
    private String resMsg;        // 响应信息
    private T resData;            // 响应数据
}
```

### 4.2 `ResponseUtils`

```java
ResponseUtils.success();                      // success + null
ResponseUtils.success(data);                  // success + data
ResponseUtils.success(data, "操作成功");
ResponseUtils.fail(500, "服务器异常");
ResponseUtils.fail(errCodeDefinition, "业务异常");
ResponseUtils.fail(500, "操作失败", "详细错误信息");
```

### 4.3 Controller 使用

```java
@RestController
@RequestMapping("/order")
public class OrderController {

    @PostMapping
    public ResponseResult<OrderDTO> create(@RequestBody OrderCreateReq req) {
        OrderDTO order = orderService.create(req);
        return ResponseUtils.success(order);
    }

    @GetMapping("/{id}")
    public ResponseResult<OrderDTO> get(@PathVariable Long id) {
        return ResponseUtils.success(orderService.getById(id));
    }
}
```

---

## 5. 注解

### 5.1 `@LoginCheck`

标记需要登录态的 Controller / 方法：

```java
@RestController
@RequestMapping("/order")
@LoginCheck                                       // 类级：所有方法需登录
public class OrderController {

    @GetMapping("/list")
    public ResponseResult<List<OrderDTO>> list() { ... }

    @PostMapping
    public ResponseResult<OrderDTO> create(@RequestBody OrderCreateReq req) { ... }

    @LoginCheck(false)                            // 方法级：覆盖类级，设置无需登录
    @GetMapping("/public")
    public ResponseResult<?> publicEndpoint() { ... }
}
```

> `@LoginCheck` 仅作为**标记**，实际登录校验由业务方注册的 `SecurityValidator` 完成（详见 `mujin-web-security`）。

### 5.2 `@AccessLimit`

访问限流（默认 3 秒内最多 10 次，超出禁用 10 秒）：

```java
@PostMapping("/sms/send")
@AccessLimit(value = 60, maxVisits = 1, forbiddenSecond = 60)   // 60 秒内最多 1 次，禁用 60 秒
public ResponseResult<?> sendSms(@RequestBody SmsReq req) {
    smsService.send(req.getPhone());
    return ResponseUtils.success();
}
```

| 属性 | 默认 | 说明 |
| --- | --- | --- |
| `value` / `second` | 3L | 时间窗口（秒） |
| `maxVisits` | 10L | 时间窗口内最大访问次数 |
| `forbiddenSecond` | 10L | 超出后禁用时长（秒） |

> `@AccessLimit` 仅作为**标记**，实际限流由业务方注册的 `SecurityValidator` 完成。

---

## 6. 登录用户管理

### 6.1 `LoginUserModel` 接口

```java
public interface LoginUserModel {
    String getAccount();
    String getUserName();
    Long getId();
    String getToken();
    // ... 业务可扩展
}
```

### 6.2 `LoginUserManager` 接口

```java
public interface LoginUserManager {
    void setLoginUser(LoginUserModel loginUser);
    LoginUserModel getLoginUserByRequest(Object request);
    LoginUserModel getLoginUserByToken(String token);
    void deleteLoginUser(String token);
    void deleteLoginUserById(String... redisId);
    void refreshLoginTime(String token);
    LoginUserModel getLoginUser(String cacheId);
    String getCacheId(String token);
}
```

### 6.3 内置实现

`mujin-web-cache` 提供 `RedisLoginUserManager`（每请求 redis 往返已优化：TTL 阈值续期、批量删除）：

```java
@Autowired
private LoginUserManager loginUserManager;

public void login(String account) {
    LoginUserModel user = userService.findByAccount(account);
    loginUserManager.setLoginUser(user);
}

public LoginUserModel currentLoginUser() {
    return LoginUserContextHolder.getLoginUser();
}
```

业务可自定义 `LoginUserManager`（如基于 Session / JWT / OAuth2），标注 `@Primary` 覆盖框架默认实现。

### 6.4 `LoginUserContextHolder`：当前登录用户请求级缓存

避免业务代码每次获取当前用户都触发 Redis IO。业务代码任意层级直接调用，**无需传 request、无需自己管理 ThreadLocal**：

```java
LoginUserModel user = LoginUserContextHolder.getLoginUser();
if (user != null) {
    Long userId = user.getId();
}
```

工作机制：

1. **存储介质**：Spring `RequestContextHolder` 绑定的请求属性（底层线程变量，但由 Spring MVC 在每次请求结束时自动重置、随请求对象销毁）——**无需手动清除**，线程池复用不串数据、不泄漏
2. **惰性解析**：请求属性未命中且请求头携带 token 时，通过注册的 `LoginUserManager` 查询一次并缓存到当前请求；同请求内后续调用全部命中内存缓存（含"已解析但未登录"的哨兵标记，无效 token 不会反复触发 IO）
3. **可选依赖**：容器中存在 `LoginUserManager` 实现（如 cache 模块的 `RedisLoginUserManager`）时自动注册生效；无实现时 `getLoginUser()` 返回 null，不报错
4. **与 security 模块协同**：`@LoginCheck` 校验通过后校验器会把已查出的用户直接写入 holder，业务侧获取时**零额外 IO**
5. **非 Web 线程**（异步线程、定时任务）：`getLoginUser()` 返回 null

API：

| 方法 | 说明 |
| --- | --- |
| `getLoginUser()` | 获取当前登录用户（缓存优先，惰性解析） |
| `setLoginUser(user)` | 直接写入缓存（供校验器复用已查出的对象） |
| `clear()` | 显式提前失效（正常无需调用，请求结束自动清理） |
| `register(manager)` | 注册兜底 `LoginUserManager`（自动装配调用，业务无需关心） |

---

## 7. 请求包装

### 7.1 `MjHttpRequestWrapper`

将 `HttpServletRequest` 包装为可多次读取 body：

```java
HttpServletRequest wrapped = new MjHttpRequestWrapper(request);

// 第一次读取
byte[] body1 = StreamUtils.copyToByteArray(wrapped.getInputStream());

// 第二次读取（仍然能读到）
byte[] body2 = StreamUtils.copyToByteArray(wrapped.getInputStream());
```

### 7.2 启用方式

由 `mujin-web-security` 模块根据 `mujin.web.config.request.security.wrapper-enable=true` 自动包装。

---

## 8. 配置属性

### 8.1 `CommonsProperties`（`mujin.web.config.commons`）

| 字段 | 类型 | 默认 | 说明 |
| --- | --- | --- | --- |
| `encryptManagerType` | `CommonsConfigEnum` | `DEFAULT` | 加密管理器类型（DEFAULT / REDIS） |
| `loginUserManagerType` | `CommonsConfigEnum` | `DEFAULT` | 登录用户管理器类型（DEFAULT / REDIS） |

### 8.2 `CorsConfigProperties`（`mujin.web.config.cors`）

| 字段 | 类型 | 默认 | 说明 |
| --- | --- | --- | --- |
| `enableCors` | boolean | false | 是否开启 CORS |
| `mappingPathPattern` | String | `/**` | 跨域路径 |
| `allowedOriginPatterns` | String[] | `["*"]` | 允许的 origin |
| `allowedHeaders` | String[] | 常见请求头 | 允许的 header |
| `allowedMethods` | String[] | GET/POST/DELETE/PUT/OPTIONS | 允许的方法 |
| `maxAge` | long | 1800000 | 预检缓存时间（ms） |
| `allowCredentials` | boolean | true | 允许携带 cookie |

### 8.3 `RequestInfoPrintProperties`（`mujin.web.config.request`）

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `printUri` | boolean | 是否打印 URI |
| `printRequestIp` | boolean | 是否打印请求 IP |
| `printRequestOs` | boolean | 是否打印操作系统 |
| `printRequestSource` | boolean | 是否打印请求来源 |
| `printRequestBrowser` | boolean | 是否打印浏览器 |
| `printRequestParam` | boolean | 是否打印请求参数 |
| `printRequestBody` | boolean | 是否打印请求 body |

> 配置项由内置的 `RequestInfoPrintFilter`（`mujin-web-boot-starter` 自动注册，顺序最高优先级）消费：
> 全部开关关闭时一次布尔判断即跳过；body 打印依赖 `MjHttpRequestWrapper` 可重复读（自动包装，multipart/超大/chunked 请求跳过 body 并打印跳过标记）；单字段 2048 字符截断。

---

## 9. 工具类

| 工具 | 用途 |
| --- | --- |
| `IpUtils` | 获取客户端 IP（处理反向代理） |
| `TokenUtil` | Token 生成与解析 |
| `RequestHeaderFactory` | 请求头工厂 |
| `ValidatorUtils` | JSR-303 校验工具 |
| `RequestInstance` | 请求上下文访问 |
| `RequestDealHandler` | 请求处理基类 |
| `HttpServletRequestHandler` | HttpServletRequest 处理器 |
| `ServerRequestHandler` | WebFlux ServerRequest 处理器 |

---

## 10. 关键 API 总览

| 类型 | 路径 | 说明 |
| --- | --- | --- |
| 注解 | `com.mujin.commons.web.annotations.LoginCheck` | 登录校验标记 |
| 注解 | `com.mujin.commons.web.annotations.AccessLimit` | 访问限流标记 |
| 模型 | `com.mujin.commons.web.response.ResponseResult` | 统一响应 |
| 工具 | `com.mujin.commons.web.response.ResponseUtils` | 响应快捷构造 |
| 接口 | `com.mujin.commons.web.manager.LoginUserManager` | 登录用户管理 |
| 接口 | `com.mujin.commons.web.model.LoginUserModel` | 登录用户模型 |
| 类 | `com.mujin.commons.web.holder.LoginUserContextHolder` | 当前登录用户请求级缓存 |
| 类 | `com.mujin.commons.web.request.MjHttpRequestWrapper` | 请求包装器 |
| 类 | `com.mujin.commons.web.utils.IpUtils` | IP 工具 |
| 类 | `com.mujin.commons.web.utils.TokenUtil` | Token 工具 |

---

## 11. 常见问题

**Q1：`ResponseResult` 与 Spring MVC 的 `ResponseEntity` 怎么选择？**  
- `ResponseResult`：业务正常返回（成功 / 业务错误）  
- `ResponseEntity`：需要精细控制 HTTP 状态码、响应头时使用（如 201 Created + Location header）

**Q2：`@LoginCheck` 不生效？**  
默认登录校验由 `mujin-web-security` 内置的 `LoginCheckValidator` 提供，需引入该模块且容器中存在 `LoginUserManager` 实现（如 cache 模块）；也可自定义 `LoginCheckValidatorConfigurer` 覆盖默认实现。

**Q3：登录用户管理想用 Session 而不是 Redis？**  
实现 `LoginUserManager` 接口，标注 `@Primary` 覆盖框架默认的 `RedisLoginUserManager`。

**Q4：`MjHttpRequestWrapper` 必须用吗？**  
仅在需要**多次读取请求 body** 时使用（如同时记录操作日志 + 入参校验）。否则直接用原始 `HttpServletRequest` 即可。
