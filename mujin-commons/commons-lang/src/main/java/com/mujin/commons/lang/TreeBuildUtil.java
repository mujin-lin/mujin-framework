package com.mujin.commons.lang;

import com.mujin.commons.lang.model.TreeModel;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 树形结构构建工具类
 * <p>
 * 提供将扁平数据列表转换为树形结构的通用方法。
 * 特性：
 * <ol>
 * <li> 性能：时间复杂度为 O(N)，适用于万级数据量的树形构建。</li>
 * <li> 顺序保障：内部使用 LinkedHashMap，完美保留数据库查询出的原始排序（如 ORDER BY sort_order）。</li>
 * <li> 安全稳健：采用 BFS (广度优先) 计算层级，彻底杜绝深层递归导致的 StackOverflowError。</li>
 * <li> 自动计算：自动初始化子节点集合，并动态计算每个节点的层级 (level)。</li>
 * </ol>
 *
 * @author mujin
 * @date 2026-12-10
 */
public class TreeBuildUtil {

    /**
     * 【场景一】自动识别根节点并构建树形结构
     * <p>
     * 适用场景：不确定顶级节点的 parentId 具体是什么值（例如可能是 0、null 或其他随机值）。
     * 识别逻辑：遍历列表，若某节点的 parentId 为 null，或其 parentId 在当前数据集中找不到对应的节点，
     * 则判定该节点为“孤儿节点”或“顶级节点”，将其作为根节点返回。
     * </p>
     *
     * @param list 扁平数据列表（建议从数据库查出时已带有 ORDER BY 排序，以保证同级节点顺序）
     * @param <T>  实体类类型，必须实现 {@link TreeModel} 接口
     * @param <ID> 节点 ID 的数据类型
     * @return 构建成型的树形结构列表（仅包含顶级根节点，子节点已挂载在 children 属性中）
     */
    public static <T extends TreeModel<T, ID>, ID> List<T> buildTreeAutoRoot(List<T> list) {
        if (list == null || list.isEmpty()) {
            return Collections.emptyList();
        }

        // 初始化 LinkedHashMap，保证迭代顺序与插入顺序（即数据库排序）一致
        Map<ID, T> nodeMap = initializeNodeMap(list);
        Set<ID> allIds = nodeMap.keySet();

        // 自动识别根节点并挂载子节点
        List<T> rootNodes = new ArrayList<>();
        nodeMap.values().forEach(node -> {
            ID parentId = node.getParentId();

            // 核心判断：parentId 为 null，或者在 ID 集合中找不到对应的父节点（孤儿节点）
            boolean isRoot = (parentId == null) || !allIds.contains(parentId);

            if (isRoot) {
                rootNodes.add(node);
            } else {
                T parentNode = nodeMap.get(parentId);
                if (parentNode != null) {
                    // 将当前节点挂载到父节点的 children 列表中
                    parentNode.getChildren().add(node);
                }
            }
        });

        // 统一计算并赋值层级 (level)
        calculateLevels(rootNodes);

        return rootNodes;
    }

    /**
     * 指定根节点 parentId 构建树形结构
     * <p>
     * 适用场景：明确知道顶级节点的 parentId 值（例如系统菜单的顶级 parentId 固定为 0L）。
     * 识别逻辑：遍历列表，若某节点的 parentId 等于传入的 rootParentId，则判定其为根节点。
     * </p>
     *
     * @param list         扁平数据列表（建议从数据库查出时已带有 ORDER BY 排序）
     * @param rootParentId 顶级根节点的 parentId 值
     * @param <T>          实体类类型，必须实现 {@link TreeModel} 接口
     * @param <ID>         节点 ID 的数据类型
     * @return 构建成型的树形结构列表（仅包含顶级根节点，子节点已挂载在 children 属性中）
     */
    public static <T extends TreeModel<T, ID>, ID> List<T> buildTree(List<T> list, ID rootParentId) {
        if (list == null || list.isEmpty()) {
            return Collections.emptyList();
        }

        //  初始化 LinkedHashMap，保证迭代顺序与插入顺序一致
        Map<ID, T> nodeMap = initializeNodeMap(list);

        //  根据指定的 rootParentId 识别根节点并挂载子节点
        List<T> rootNodes = new ArrayList<>();
        nodeMap.values().forEach(node -> {
            ID parentId = node.getParentId();

            // 核心判断：当前节点的 parentId 是否等于传入的 rootParentId
            if (Objects.equals(parentId, rootParentId)) {
                rootNodes.add(node);
            } else {
                T parentNode = nodeMap.get(parentId);
                if (parentNode != null) {
                    // 将当前节点挂载到父节点的 children 列表中
                    parentNode.getChildren().add(node);
                }
            }
        });

        //  统一计算并赋值层级 (level)
        calculateLevels(rootNodes);

        return rootNodes;
    }

    /**
     * 初始化节点索引 Map
     * <p>
     * 使用 LinkedHashMap 收集数据，以确保后续遍历时的顺序与传入 List 的顺序完全一致。
     * 同时，在此阶段安全地初始化每个节点的 children 集合，防止后续挂载时出现空指针异常。
     * </p>
     *
     * @param list 扁平数据列表
     * @return 以节点 ID 为 Key，节点对象为 Value 的 LinkedHashMap
     */
    private static <T extends TreeModel<T, ID>, ID> Map<ID, T> initializeNodeMap(List<T> list) {
        return list.stream()
                .collect(Collectors.toMap(
                        TreeModel::getId,
                        node -> {
                            // 若实体类中 children 为 null，则初始化为空 ArrayList
                            if (node.getChildren() == null) {
                                node.setChildren(new ArrayList<>());
                            }
                            return node;
                        },
                        // 遇到重复 ID 时保留原有的节点，防止数据库脏数据导致抛出 Duplicate key 异常
                        (existing, replacement) -> existing,
                        // 指定使用 LinkedHashMap 以保留插入顺序
                        LinkedHashMap::new
                ));
    }

    /**
     * 使用 BFS (广度优先搜索) 统一计算并赋值节点层级 (level)
     * <p>
     * 采用队列 (Queue) 代替递归，从根节点开始逐层向下遍历。
     * 这种非递归方式不仅时间复杂度为严格的 O(N)，还能彻底避免因树层级过深而导致的 JVM 栈溢出 (StackOverflowError)。
     * </p>
     *
     * @param rootNodes 顶级根节点列表
     */
    private static <T extends TreeModel<T, ID>, ID> void calculateLevels(List<T> rootNodes) {
        Queue<T> queue = new LinkedList<>();

        // 初始化：将根节点入队，并设置顶级节点层级为 1
        rootNodes.forEach(root -> {
            root.setLevel(1);
            queue.offer(root);
        });

        // BFS 遍历
        while (!queue.isEmpty()) {
            T currentNode = queue.poll();
            List<T> children = currentNode.getChildren();

            if (children != null && !children.isEmpty()) {
                children.forEach(child -> {
                    // 子节点层级 = 当前父节点层级 + 1
                    child.setLevel(currentNode.getLevel() + 1);
                    // 将子节点加入队列，继续向下计算
                    queue.offer((T) child);
                });
            }
        }
    }
}
