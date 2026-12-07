package com.mujin.logging.executor;

import com.mujin.logging.configuration.LoggingProperties;
import lombok.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.task.TaskDecorator;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 操作日志异步写入线程池
 * <p>
 * 基于 Spring {@link ThreadPoolTaskExecutor} 构建，参数遵循设计文档：
 * <ul>
 *     <li>corePoolSize = {@code mujin.logging.thread-pool-size}（默认 4）</li>
 *     <li>maxPoolSize = core * 2（默认 8）</li>
 *     <li>queueCapacity = {@code mujin.logging.queue-capacity}（默认 1024）</li>
 *     <li>rejectedExecutionHandler = 丢弃策略 + 丢弃计数：队列满时直接丢弃（操作日志可容忍丢失），
 *         绝不让请求线程同步执行 DB/Kafka IO 阻塞业务</li>
 * </ul>
 * 通过 {@link MdcTaskDecorator} 透传 SLF4J {@link MDC}，确保子线程可读取父线程的 traceId。
 * <p>
 * 由 {@code LoggingAutoConfiguration} 装配为名为 {@code loggingTaskExecutor} 的 Bean。
 *
 * @author mujin
 * @date 2026/08/09
 */
public class LoggingExecutor extends ThreadPoolTaskExecutor {

    private static final long serialVersionUID = 1L;

    private static final Logger LOG = LoggerFactory.getLogger(LoggingExecutor.class);

    /**
     * 丢弃计数（每累计 {@link #WARN_LOG_INTERVAL} 条输出一次 WARN，防刷屏）
     */
    private final AtomicLong discardedCount = new AtomicLong(0);

    /**
     * 丢弃告警输出间隔（每丢弃这么多条打印一次 WARN）
     */
    private static final long WARN_LOG_INTERVAL = 100L;

    /**
     * 构造一个根据 {@link LoggingProperties} 初始化的线程池
     *
     * @param properties 操作日志配置
     */
    public LoggingExecutor(LoggingProperties properties) {
        int core = Math.max(1, properties.getThreadPoolSize());
        setCorePoolSize(core);
        setMaxPoolSize(core * 2);
        setQueueCapacity(Math.max(1, properties.getQueueCapacity()));
        setKeepAliveSeconds(60);
        setThreadNamePrefix("logging-");
        // 拒绝策略：队列满时直接丢弃（日志可容忍丢失），绝不让请求线程同步执行存储 IO
        setRejectedExecutionHandler((runnable, executor) -> {
            long count = discardedCount.incrementAndGet();
            if (count % WARN_LOG_INTERVAL == 1) {
                LOG.warn("[OPERATION-LOG] Logging queue is full, task discarded. totalDiscarded={}, queueCapacity={}, "
                        + "consider increasing mujin.logging.queue-capacity or thread-pool-size", count, getQueueCapacity());
            }
        });
        // 透传 MDC（如 traceId），保证异步线程可读到父线程上下文
        setTaskDecorator(new MdcTaskDecorator());
        // 允许核心线程超时回收
        setAllowCoreThreadTimeOut(true);
        // 关闭时等待任务完成，避免日志丢失
        setWaitForTasksToCompleteOnShutdown(true);
        setAwaitTerminationSeconds(10);
    }

    /**
     * 获取累计丢弃的任务数（供监控/测试观察）
     *
     * @return long 累计丢弃数
     */
    public long getDiscardedCount() {
        return discardedCount.get();
    }

    /**
     * MDC 透传装饰器：将父线程的 {@link MDC} 上下文快照传递给子线程
     *
     * @author mujin
     * @date 2026/08/09
     */
    private static class MdcTaskDecorator implements TaskDecorator {

        @Override
        public Runnable decorate(@NonNull Runnable runnable) {
            // 捕获父线程 MDC 快照（traceId / 自定义 key）
            Map<String, String> context = MDC.getCopyOfContextMap();
            return () -> {
                Map<String, String> previous = MDC.getCopyOfContextMap();
                if (context == null) {
                    MDC.clear();
                } else {
                    MDC.setContextMap(context);
                }
                try {
                    runnable.run();
                } finally {
                    // 恢复线程原本的 MDC，避免污染线程池复用的下一个任务
                    if (previous == null) {
                        MDC.clear();
                    } else {
                        MDC.setContextMap(previous);
                    }
                }
            };
        }
    }
}
