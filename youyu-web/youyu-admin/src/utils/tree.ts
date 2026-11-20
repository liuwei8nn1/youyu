interface TreeSource {
  id: number
  parentId: number
  children?: this[]
}

/**
 * 平铺列表 → 树
 * <p>
 * 父子关系由 `parentId` 决定；父节点不在列表中（或等于 rootId）时视为根节点，
 * 避免菜单被误删后整棵子树消失。
 */
export function buildTree<T extends TreeSource>(list: T[], rootId = 0): T[] {
  const nodes = list.map((item) => ({ ...item, children: [] as T[] }))
  const nodeMap = new Map(nodes.map((node) => [node.id, node]))
  const roots: T[] = []

  nodes.forEach((node) => {
    const parent = node.parentId !== rootId ? nodeMap.get(node.parentId) : undefined
    if (parent) {
      parent.children!.push(node)
    } else {
      roots.push(node)
    }
  })

  return roots
}

/**
 * 深度优先拍平（父节点在前）
 */
export function flattenTree<T extends { children?: T[] }>(nodes: T[]): T[] {
  return nodes.flatMap((node) => [node, ...flattenTree(node.children ?? [])])
}

/**
 * 收集整棵树的节点 id
 */
export function collectTreeIds<T extends { id: number; children?: T[] }>(nodes: T[]): number[] {
  return flattenTree(nodes).map((node) => node.id)
}
