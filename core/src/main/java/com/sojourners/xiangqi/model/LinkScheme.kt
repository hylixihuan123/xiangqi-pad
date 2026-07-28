package com.sojourners.xiangqi.model

/**
 * 关键词组（一个优先级下的多个关键词）
 * @param keywords 关键词列表，如 ["再来", "一局"]
 * @param priority 优先级（1最高，5最低）
 */
data class KeywordGroup(
    val keywords: List<String>,
    val priority: Int
)

/**
 * 自动连线方案
 * @param id 方案ID（内置=1，用户自定义从100开始）
 * @param name 方案名称
 * @param groups 关键词组列表（最多5组）
 * @param isBuiltin 是否内置方案
 */
data class LinkScheme(
    val id: Int,
    val name: String,
    val groups: List<KeywordGroup>,
    val isBuiltin: Boolean
) {
    /** 获取按优先级排序的关键词组 */
    fun getSortedGroups(): List<KeywordGroup> = groups.sortedBy { it.priority }

    /** 获取指定优先级的关键词组 */
    fun getGroupByPriority(priority: Int): KeywordGroup? = groups.find { it.priority == priority }

    companion object {
        /** 内置默认方案（不可编辑不可删除） */
        val DEFAULT = LinkScheme(
            id = 1,
            name = "天天JJ测评人机自动续盘",
            isBuiltin = true,  // 内置方案，不可编辑不可删除
            groups = listOf(
                KeywordGroup(listOf("再来", "一局"), 1),
                KeywordGroup(listOf("开始"), 2),
                KeywordGroup(listOf("确定"), 3)
            )
        )

        /** 方案列表（从存储读取，若无则返回默认） */
        fun getSchemes(userSchemes: List<LinkScheme>): List<LinkScheme> {
            return if (userSchemes.isEmpty()) listOf(DEFAULT) else userSchemes
        }

        /** 获取内置方案（ID=1） */
        fun getBuiltin(id: Int): LinkScheme? = if (id == 1) DEFAULT else null
    }
}