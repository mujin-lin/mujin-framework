package com.mujin.commons.web.utils;


import cn.hutool.core.util.ArrayUtil;
import cn.hutool.core.util.StrUtil;
import com.mujin.commons.web.constants.RequestConstants;
import org.springframework.util.ObjectUtils;

import java.net.*;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 获取 IP 方法
 *
 * @author mujin
 */
@SuppressWarnings("unused")
public final class IpUtils {
    /**
     * 优先匹配的网卡名称前缀（按优先级排序）
     */
    private static final String[] PREFERRED_NIC_PREFIXES = {"eth", "en", "bond", "wlan"};

    /**
     * 匹配常见的无效/虚拟网卡前缀
     */
    private static final Pattern INVALID_NIC_PATTERN = Pattern.compile("^(lo|docker|veth|br-|virbr|vmnet|tun|tap|utun).*");

    /**
     * 静态缓存，部署服务器 ip
     */
    private static volatile String SERVER_IP;
    /**
     * 部署服务器网络名
     */
    private static volatile String HOST_NAME;


    /**
     * 私有化常量构造
     */
    private IpUtils() {

    }

    static {
        // 静态块兜底（防止非 Spring 环境下调用）
        if (SERVER_IP == null) {
            initServerInfo();
        }
    }

    /**
     * 获取请求的IP地址
     *
     * @param request httpServletRequest
     * @return String
     * @date 2021/5/6
     */
    public static <T> String getIpAddr(T request) {
        return RequestHeaderFactory.getIp(request);
    }

    /**
     * ip 转换
     *
     * @param originalIp the originalIp
     * @return String
     * @date 2026/05/06
     */
    public static String transferIp(String originalIp) {
        originalIp = getMultistageReverseProxyIp(originalIp);
        originalIp = RequestConstants.IPV6_LOCALHOST.equals(originalIp) ? RequestConstants.LOCALHOST : getMultistageReverseProxyIp(originalIp);
        return StrUtil.isBlank(originalIp) ? RequestConstants.UNKNOWN : originalIp;
    }

    /**
     * 从多级反向代理中获得第一个非unknown IP地址
     *
     * @param ip 获得的IP地址
     * @return 第一个非unknown IP地址
     */
    private static String getMultistageReverseProxyIp(String ip) {
        // 多级反向代理检测
        if (ip != null && ip.indexOf(",") > 0) {
            final String[] ips = ip.trim().split(",");
            for (String subIp : ips) {
                if (!isUnknown(subIp)) {
                    ip = subIp;
                    break;
                }
            }
        }
        return StrUtil.sub(ip, 0, 255);
    }

    /**
     * 检测给定字符串是否为未知，多用于检测HTTP请求相关
     *
     * @param checkString 被检测的字符串
     * @return 是否未知
     */
    private static boolean isUnknown(String checkString) {
        return StrUtil.isBlank(checkString) || RequestConstants.UNKNOWN.equalsIgnoreCase(checkString);
    }

    /**
     * 是否为内部 ip
     *
     * @param ip ip地址
     * @return boolean
     */
    public static boolean internalIp(String ip) {
        byte[] addr = textToNumericFormatV4(ip);
        return internalIp(addr) || RequestConstants.LOCALHOST.equals(ip);
    }


    private static boolean internalIp(byte[] addr) {
        if (ArrayUtil.isEmpty(addr) || ObjectUtils.isEmpty(addr) || addr.length < 2) {
            return true;
        }
        final byte b0 = addr[0];
        final byte b1 = addr[1];
        // 10.x.x.x/8
        final byte section1 = 0x0A;
        // 172.16.x.x/12
        final byte section2 = (byte) 0xAC;
        final byte section3 = (byte) 0x10;
        final byte section4 = (byte) 0x1F;
        // 192.168.x.x/16
        final byte section5 = (byte) 0xC0;
        final byte section6 = (byte) 0xA8;
        switch (b0) {
            case section1:
                return true;
            case section2:
                if (b1 >= section3 && b1 <= section4) {
                    return true;
                }
            case section5:
                if (b1 == section6) {
                    return true;
                }
            default:
                return false;
        }
    }

    /**
     * 将IPv4地址转换成字节
     *
     * @param text IPv4地址
     * @return byte 字节
     */
    public static byte[] textToNumericFormatV4(String text) {
        if (StrUtil.isBlank(text)) {
            return null;
        }

        byte[] bytes = new byte[4];
        String[] elements = text.split("\\.", -1);
        try {
            long l;
            int i;
            switch (elements.length) {
                case 1:
                    l = Long.parseLong(elements[0]);
                    if ((l < 0L) || (l > 4294967295L)) {
                        return null;
                    }
                    bytes[0] = (byte) (int) (l >> 24 & 0xFF);
                    bytes[1] = (byte) (int) ((l & 0xFFFFFF) >> 16 & 0xFF);
                    bytes[2] = (byte) (int) ((l & 0xFFFF) >> 8 & 0xFF);
                    bytes[3] = (byte) (int) (l & 0xFF);
                    break;
                case 2:
                    l = Integer.parseInt(elements[0]);
                    if ((l < 0L) || (l > 255L)) {
                        return null;
                    }
                    bytes[0] = (byte) (int) (l & 0xFF);
                    l = Integer.parseInt(elements[1]);
                    if ((l < 0L) || (l > 16777215L)) {
                        return null;
                    }
                    bytes[1] = (byte) (int) (l >> 16 & 0xFF);
                    bytes[2] = (byte) (int) ((l & 0xFFFF) >> 8 & 0xFF);
                    bytes[3] = (byte) (int) (l & 0xFF);
                    break;
                case 3:
                    for (i = 0; i < 2; ++i) {
                        l = Integer.parseInt(elements[i]);
                        if ((l < 0L) || (l > 255L)) {
                            return null;
                        }
                        bytes[i] = (byte) (int) (l & 0xFF);
                    }
                    l = Integer.parseInt(elements[2]);
                    if ((l < 0L) || (l > 65535L)) {
                        return null;
                    }
                    bytes[2] = (byte) (int) (l >> 8 & 0xFF);
                    bytes[3] = (byte) (int) (l & 0xFF);
                    break;
                case 4:
                    for (i = 0; i < 4; ++i) {
                        l = Integer.parseInt(elements[i]);
                        if ((l < 0L) || (l > 255L)) {
                            return null;
                        }
                        bytes[i] = (byte) (int) (l & 0xFF);
                    }
                    break;
                default:
                    return null;
            }
        } catch (NumberFormatException e) {
            return null;
        }
        return bytes;
    }

    /**
     * 获取部署服务器 ip 地址
     *
     * @return ip 地址
     */
    public static String getServerIp() {
        return SERVER_IP;
    }

    /**
     * 获取部署服务器网络名
     *
     * @return 网络名
     */
    public static String getHostName() {
        return HOST_NAME;
    }

    /**
     * 初始化服务器信息
     */
    private static synchronized void initServerInfo() {
        if (StrUtil.isNotBlank(SERVER_IP)) {
            // 防止重复初始化
            return;
        }

        // 其次尝试从系统环境变量获取
        String envIp = System.getenv("SERVER_IP");
        if (envIp != null && !envIp.trim().isEmpty()) {
            SERVER_IP = envIp.trim();
            HOST_NAME = resolveHostName();
            return;
        }

        // 最后通过网卡遍历自动探测
        SERVER_IP = resolveServerIpByInterfaces();
        HOST_NAME = resolveHostName();
    }

    /**
     * 解析 hostname
     *
     * @return hostname
     */
    private static String resolveHostName() {
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (Exception e) {
            return "unknown";
        }
    }

    /**
     * 从服务器网卡中获取服务器 ip
     *
     * @return 服务器 ip
     */
    private static String resolveServerIpByInterfaces() {
        try {
            // 收集所有符合条件的 IP，按网卡优先级排序
            Map<String, String> nicIpMap = new HashMap<>();
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();

            while (interfaces.hasMoreElements()) {
                NetworkInterface ni = interfaces.nextElement();

                if (!ni.isUp() || ni.isLoopback() || ni.isVirtual()) {
                    continue;
                }
                if (INVALID_NIC_PATTERN.matcher(ni.getName()).matches()) {
                    continue;
                }

                Enumeration<InetAddress> addresses = ni.getInetAddresses();
                while (addresses.hasMoreElements()) {
                    InetAddress addr = addresses.nextElement();
                    if (isValidIpv4(addr)) {
                        // 记录网卡名和 IP，后续按优先级挑选
                        nicIpMap.put(ni.getName(), addr.getHostAddress());
                        // 一个网卡取一个有效 IP 即可
                        break;
                    }
                }
            }

            // 按优先网卡前缀顺序查找
            for (String prefix : PREFERRED_NIC_PREFIXES) {
                for (Map.Entry<String, String> entry : nicIpMap.entrySet()) {
                    if (entry.getKey().startsWith(prefix)) {
                        return entry.getValue();
                    }
                }
            }

            // 如果没有匹配到优先网卡，返回任意一个有效的
            return nicIpMap.values().stream().findFirst().orElse(RequestConstants.LOCALHOST);

        } catch (SocketException ignored) {
        }
        return RequestConstants.LOCALHOST;
    }

    /**
     * 判断是否要排除当前 ip
     *
     * @param addr 网络地址的实例
     * @return 是否排除
     */
    private static boolean isValidIpv4(InetAddress addr) {
        return addr instanceof Inet4Address
                && !addr.isLoopbackAddress()
                && !addr.isLinkLocalAddress()
                && !addr.isMulticastAddress()
                // 排除 0.0.0.0
                && !addr.isAnyLocalAddress();
    }

}
