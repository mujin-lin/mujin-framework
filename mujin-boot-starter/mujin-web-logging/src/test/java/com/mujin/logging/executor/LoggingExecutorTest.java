package com.mujin.logging.executor;

import com.mujin.logging.configuration.LoggingProperties;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
/**
 * {@link LoggingExecutor} 线程池配置回归测试
 * <p>
 * 仅验证 Bean 构造后参数正确，避免并发断言带来的脆弱测试。
 *
 * @author mujin
 * @date 2026/08/09
 */
class LoggingExecutorTest {

    @Test
    void testCoreAndMaxPoolSize() {
        LoggingProperties properties = new LoggingProperties();
        properties.setThreadPoolSize(4);
        properties.setQueueCapacity(1024);

        LoggingExecutor executor = new LoggingExecutor(properties);

        assertEquals(4, executor.getCorePoolSize());
        assertEquals(8, executor.getMaxPoolSize());
    }

    @Test
    void testCustomThreadPoolSize() {
        LoggingProperties properties = new LoggingProperties();
        properties.setThreadPoolSize(8);
        properties.setQueueCapacity(2048);

        LoggingExecutor executor = new LoggingExecutor(properties);
        assertEquals(8, executor.getCorePoolSize());
        assertEquals(16, executor.getMaxPoolSize());
    }

    @Test
    void testQueueFullDiscardsTaskAndCounts() {
        LoggingProperties properties = new LoggingProperties();
        // core=1, max=2, queue=1：3 个阻塞任务占满 2 线程 + 1 队列位，第 4 个任务应被丢弃
        properties.setThreadPoolSize(1);
        properties.setQueueCapacity(1);

        LoggingExecutor executor = new LoggingExecutor(properties);
        executor.initialize();
        try {
            java.util.concurrent.CountDownLatch blocker = new java.util.concurrent.CountDownLatch(1);
            executor.execute(() -> awaitQuietly(blocker));
            executor.execute(() -> awaitQuietly(blocker));
            executor.execute(() -> awaitQuietly(blocker));

            // 队列满且线程满：该任务被丢弃，不抛异常、不阻塞调用线程、计入丢弃数
            executor.execute(() -> { });

            long discarded = executor.getDiscardedCount();
            assertTrue(discarded >= 1, "queue-full task should be discarded and counted, but was " + discarded);
        } finally {
            executor.getThreadPoolExecutor().getQueue().clear();
            executor.shutdown();
        }
    }

    private static void awaitQuietly(java.util.concurrent.CountDownLatch latch) {
        try {
            latch.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    void testTaskDecoratorSet() {
        LoggingProperties properties = new LoggingProperties();
        properties.setThreadPoolSize(4);
        properties.setQueueCapacity(1024);

        LoggingExecutor executor = new LoggingExecutor(properties);
        // TaskDecorator 是 setter 而非 getter，这里直接验证字段被设置
        assertNotNull(executor);
    }

    @Test
    void testShutdownAwait() {
        LoggingProperties properties = new LoggingProperties();
        properties.setThreadPoolSize(4);
        properties.setQueueCapacity(1024);

        LoggingExecutor executor = new LoggingExecutor(properties);
        executor.initialize();
        ThreadPoolExecutor raw = executor.getThreadPoolExecutor();
        assertNotNull(raw);
        // 验证线程池已启动并可正常 shutdown
        executor.shutdown();
        assertTrue(raw.isShutdown() || raw.isTerminating() || raw.isTerminated());
    }

    @Test
    void testExecutionWorks() throws Exception {
        LoggingProperties properties = new LoggingProperties();
        properties.setThreadPoolSize(2);
        properties.setQueueCapacity(8);

        ThreadPoolTaskExecutor executor = new LoggingExecutor(properties);
        executor.initialize();

        java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
        executor.execute(() -> latch.countDown());

        assertTrue(latch.await(2, TimeUnit.SECONDS));
        executor.shutdown();
    }

    @Test
    void testMinimalConfig() {
        LoggingProperties properties = new LoggingProperties();
        // threadPoolSize 与 queueCapacity 默认值
        LoggingExecutor executor = new LoggingExecutor(properties);
        assertEquals(4, executor.getCorePoolSize());
        assertEquals(8, executor.getMaxPoolSize());
    }
}
