package com.tangkinhcac.app.feature.community

import com.tangkinhcac.app.data.model.CommunityComment

/** Normalized IDs let a reply appear only once, even when previews overlap paginated results. */
data class CommunityThread(
    val roots: List<Long> = emptyList(),
    val comments: Map<Long, CommunityComment> = emptyMap(),
    val children: Map<Long, List<Long>> = emptyMap(),
    val replyPages: Map<Long, Int> = emptyMap(),
    val moreReplies: Set<Long> = emptySet(),
) {
    fun merge(
        incoming: List<CommunityComment>,
        parentId: Long? = null,
        page: Int = 0,
        hasMore: Boolean = false,
    ): CommunityThread {
        val updated = comments.toMutableMap()
        val branches = children.toMutableMap()
        val more = moreReplies.toMutableSet()
        val queue = ArrayDeque(incoming)
        while (queue.isNotEmpty()) {
            val comment = queue.removeFirst()
            if (comment.id <= 0 || comment.parentId == comment.id) continue
            updated[comment.id] = comment.copy(replies = emptyList())
            if (comment.replies.isNotEmpty()) {
                branches[comment.id] = (branches[comment.id].orEmpty() + comment.replies.map { it.id }).distinct()
                queue.addAll(comment.replies)
            }
            if (comment.replyCount > branches[comment.id].orEmpty().size) more.add(comment.id)
        }
        val ids = incoming.map { it.id }
        if (parentId != null) {
            branches[parentId] = ((if (page == 1) emptyList() else branches[parentId].orEmpty()) + ids).distinct()
            if (hasMore) more.add(parentId) else more.remove(parentId)
        }
        return copy(
            roots = if (parentId == null) (roots + ids).distinct() else roots,
            comments = updated,
            children = branches,
            moreReplies = more,
            replyPages = if (parentId == null) replyPages else replyPages + (parentId to page),
        )
    }

    fun rows(): List<Pair<CommunityComment, Int>> {
        val result = mutableListOf<Pair<CommunityComment, Int>>()
        val visited = mutableSetOf<Long>()
        val stack = ArrayDeque(roots.reversed().map { it to 0 })
        while (stack.isNotEmpty()) {
            val (id, depth) = stack.removeLast()
            if (!visited.add(id)) continue
            val comment = comments[id] ?: continue
            // shortcut: branches are hidden locally, sync totals when the API supports cascading deletion.
            if (comment.isDeleted) continue
            result.add(comment to depth)
            children[id].orEmpty().asReversed().forEach { stack.addLast(it to depth + 1) }
        }
        return result
    }
}
