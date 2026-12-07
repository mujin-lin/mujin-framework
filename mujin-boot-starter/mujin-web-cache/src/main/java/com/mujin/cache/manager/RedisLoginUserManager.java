package com.mujin.cache.manager;

import cn.hutool.core.collection.CollectionUtil;
import cn.hutool.core.util.StrUtil;
import com.mujin.commons.web.manager.LoginUserManager;
import com.mujin.commons.web.model.LoginUserModel;
import com.mujin.commons.web.utils.TokenUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.serializer.RedisSerializer;
import org.springframework.util.Assert;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

/**
 *
 * @author mujin
 * @date 2026/5/6
 */
public class RedisLoginUserManager implements LoginUserManager {

    private final Logger log = LoggerFactory.getLogger(RedisLoginUserManager.class);


    private final StringRedisTemplate stringRedisTemplate;

    private final RedisTemplate<String, LoginUserModel> redisTemplate;

    private final String CACHE_NUM_SUFFIX = "_cache_num";

    /**
     * 登录超时时间
     */
    private static final Duration LOGIN_TIMEOUT = Duration.ofMinutes(30L);

    /**
     * 续期下限阈值：剩余 TTL 低于该值才续期（避免每个请求都触发 3 次 expire 写放大）
     */
    private static final Duration REFRESH_THRESHOLD = Duration.ofMinutes(5L);


    public RedisLoginUserManager(StringRedisTemplate stringRedisTemplate, RedisTemplate<String, LoginUserModel> redisTemplate) {
        this.stringRedisTemplate = stringRedisTemplate;
        this.redisTemplate = redisTemplate;
    }

    /**
     * 添加用户到redis中
     *
     * @param loginUser 登录对象
     * @date 2026/05/06 16:17
     **/
    @Override
    public void setLoginUser(LoginUserModel loginUser) {
        Assert.notNull(loginUser.getCacheId(), "token is userId, failed to set Redis user");
        Assert.notNull(loginUser.getToken(), "token is null, failed to set Redis user");

        if (loginUser.isSingleLogin()) {
            // 检查redis中是否存储当前用户，如果有则删除，并重新添加
            LoginUserModel oldLoginUser = this.getLoginUser(loginUser.getCacheId());
            if (oldLoginUser != null) {
                // 旧登录用户的 cacheId/token 已知，直接按对象删除，省一次 token -> cacheId 查询
                this.deleteLoginUserOf(oldLoginUser);
            }
        }

        log.debug("RedisLoginUserManager createLoginUser login name:{} , login token:{} , login id:{}", loginUser.getUserName(), loginUser.getToken(), loginUser.getCacheId());

        // 添加token
        stringRedisTemplate.opsForValue().set(loginUser.getToken(), loginUser.getCacheId(), LOGIN_TIMEOUT);
        // 添加登录对象
        redisTemplate.opsForValue().set(loginUser.getCacheId(), loginUser, LOGIN_TIMEOUT);

        this.putCacheIdNum(loginUser.getCacheId());

    }

    /**
     * 通过请求对象获取 token
     *
     * @param request 请求对象
     * @return LoginUser
     * @date 2024/06/08
     */
    @Override
    public LoginUserModel getLoginUserByRequest(Object request) {
        String token = TokenUtil.getTokenFromServlet(request);
        if (StrUtil.isBlank(token)) {
            return null;
        }
        return this.getLoginUserByToken(token);
    }

    /**
     * 获取redis中的LoginUser
     *
     * @param token 登录令牌
     * @return LoginUserModel
     * @date 2026/05/06 16:17
     **/
    @Override
    public LoginUserModel getLoginUserByToken(String token) {
        // 判断token是否为空，为空则返回null
        if (StrUtil.isBlank(token)) {
            return null;
        }
        String loginUserId = this.getCacheId(token);
        // 判断登录对象是否为空，为空则返回null
        if (StrUtil.isBlank(loginUserId)) {
            return null;
        }
        try {
            return this.getLoginUser(loginUserId);
        } catch (Exception e) {
            log.debug("get user has error: ", e);
            return null;
        }
    }

    /**
     * 删除redis中的user
     *
     * @param token 登录的令牌
     * @date 2026/05/06 16:17
     **/
    @Override
    public void deleteLoginUser(String token) {
        String cacheId = this.getCacheId(token);
        if (StrUtil.isNotBlank(cacheId)) {
            redisTemplate.delete(cacheId);
        }
        stringRedisTemplate.delete(token);
        if (StrUtil.isNotBlank(cacheId)) {
            this.decrOrRemoveCacheIdNum(cacheId);
        }
    }

    @Override
    public void refreshLoginTime(String token) {
        if (StrUtil.isBlank(token)) {
            return;
        }
        // 过期时间（1 次往返）；剩余 TTL 充足时直接返回，不做任何写操作
        long expire = stringRedisTemplate.getExpire(token, TimeUnit.SECONDS);
        if (expire < 0 || expire >= REFRESH_THRESHOLD.getSeconds()) {
            return;
        }
        // 仅在需要续期时才查询 cacheId（原实现每次续期都多一次 GET，且 TTL < 30min 条件恒真导致每请求 3 次 expire 写）
        String cacheId = stringRedisTemplate.opsForValue().get(token);
        if (StrUtil.isBlank(cacheId)) {
            return;
        }
        stringRedisTemplate.expire(token, LOGIN_TIMEOUT);
        redisTemplate.expire(cacheId, LOGIN_TIMEOUT);
        stringRedisTemplate.expire(cacheId + CACHE_NUM_SUFFIX, LOGIN_TIMEOUT);
    }


    /**
     * 通过userId获取redis中的LoginUser
     *
     * @param userId 用户id
     * @return LoginUserModel
     * @date 2026/05/06
     **/
    @Override
    public LoginUserModel getLoginUser(String userId) {
        if (redisTemplate == null) {
            log.error("RedisLoginUserManager getLoginUserByUserId stringRedisTemplate is null");
            return null;
        } else {
            return redisTemplate.opsForValue().get(userId);
        }
    }

    @Override
    public String getCacheId(String token) {
        return stringRedisTemplate.opsForValue().get(token);
    }

    /**
     * 从 redis 获取 userId
     *
     * @param token 登录令牌
     * @date 2026/05/06 14:23
     **/
    public String getLoginUserId(String token) {
        log.debug("RedisLoginUserManager getLoginUserId token" + token);
        if (stringRedisTemplate == null) {
            log.error("RedisLoginUserManager getLoginUserId stringRedisTemplate is null");
        } else {
            Object obj = stringRedisTemplate.opsForValue().get(token);
            if (obj != null) {
                return obj.toString();
            }
        }
        return null;
    }

    /**
     * 通过 id 批量删除登录对象
     *
     * @param redisId the redisId
     * @date  2026/05/06
     */
    @Override
    public void deleteLoginUserById(String... redisId) {
        log.debug("RedisLoginUserManager deleteLoginUserById id:{}", Arrays.toString(redisId));
        if (Objects.isNull(redisTemplate)) {
            log.error("RedisLoginUserManager deleteLoginUserById redisTemplate is null");
            return;
        }
        if (Objects.isNull(redisId) || redisId.length == 0) {
            return;
        }

        // 1 次 pipeline 批量取登录对象（替代 MGET 多 key 命令：每个 GET 独立路由，集群跨 slot 安全，仍只有 1 次网络往返；
        // executePipelined 会用模板的 value 序列化器逐个反序列化，结果按发送顺序与 redisId 一一对应，缺失为 null）
        List<Object> loginUsers = redisTemplate.executePipelined((RedisCallback<Object>) connection -> {
            @SuppressWarnings("unchecked")
            RedisSerializer<String> keySerializer = (RedisSerializer<String>) redisTemplate.getKeySerializer();
            for (String id : redisId) {
                 connection.stringCommands().get(keySerializer.serialize(id));
            }
            return null;
        });
        if (CollectionUtil.isEmpty(loginUsers)) {
            return;
        }
        List<String> keysToDelete = new ArrayList<>();
        List<String> numKeysToDelete = new ArrayList<>();
        for (int i = 0; i < redisId.length; i++) {
            Object loginUserO = loginUsers.get(i);
            if (Objects.isNull(loginUserO)) {
                continue;
            }
            LoginUserModel loginUser = (LoginUserModel) loginUserO;
            if (StrUtil.isNotBlank(loginUser.getToken())) {
                keysToDelete.add(loginUser.getToken());
            }
            keysToDelete.add(redisId[i]);
            numKeysToDelete.add(redisId[i] + CACHE_NUM_SUFFIX);
        }
        if (keysToDelete.isEmpty()) {
            return;
        }
        // 2 次批量 DEL（token/cacheId 键两类模板共用同一批键名）+ 1 次批量删除计数键
        stringRedisTemplate.delete(keysToDelete);
        redisTemplate.delete(keysToDelete);
        if (!numKeysToDelete.isEmpty()) {
            stringRedisTemplate.delete(numKeysToDelete);
        }
    }

    /**
     * 按已知的登录对象删除 redis 中的登录数据（token/cacheId 均已知，省去 token -> cacheId 查询往返）
     *
     * @param loginUser 登录对象
     */
    private void deleteLoginUserOf(LoginUserModel loginUser) {
        String token = loginUser.getToken();
        String cacheId = loginUser.getCacheId();
        if (StrUtil.isNotBlank(token)) {
            stringRedisTemplate.delete(token);
        }
        if (StrUtil.isNotBlank(cacheId)) {
            redisTemplate.delete(cacheId);
            this.decrOrRemoveCacheIdNum(cacheId);
        }
    }

    /**
     * 添加或者 incr 当前 cache id 的登录数量
     *
     * @param cacheId 缓存 id
     * @date  2026/05/06
     */
    private void putCacheIdNum(String cacheId) {
        String luaScript = "local cacheId = KEYS[1]\n" +
                "local setVal = ARGV[1]\n" +
                "local timeOutSecond = ARGV[2]\n" +
                "local cacheVal = redis.call('EXISTS',cacheId)\n" +
                "if (cacheVal == 1) then\n" +
                "   redis.call('INCR',cacheId)\n" +
                "else \n" +
                "   redis.call('SETEX',cacheId,timeOutSecond,setVal)\n" +
                "end";

        // 键
        List<String> keys = Collections.singletonList(cacheId + CACHE_NUM_SUFFIX);
        // 脚本对象
        DefaultRedisScript<Void> redisScript = new DefaultRedisScript<>(luaScript);
        stringRedisTemplate.execute(redisScript, keys, "1", String.valueOf(Duration.ofMinutes(30L).getSeconds()));
    }

    /**
     * 删除或递减cache id的数量
     *
     * @param cacheId 缓存id
     * @date 2024/11/19
     */
    private void decrOrRemoveCacheIdNum(String cacheId) {
        String luaScript = "local cacheId = KEYS[1]\n" +
                "local cacheVal = redis.call('EXISTS',cacheId)\n" +
                "if (cacheVal == 1) \n" +
                "then\n" +
                "  local decrVal = redis.call('DECR',cacheId)\n" +
                "  if(decrVal <= 0) \n" +
                "    then\n" +
                "       redis.call('DEL',cacheId)\n" +
                "   end\n" +
                "end";
        // 键
        List<String> keys = Collections.singletonList(cacheId + CACHE_NUM_SUFFIX);
        // 脚本对象
        DefaultRedisScript<Void> redisScript = new DefaultRedisScript<>(luaScript);
        stringRedisTemplate.execute(redisScript, keys);
    }
}
