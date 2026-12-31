package com.example.expensecalculator.data

import com.example.expensecalculator.util.tr

data class Category(
    val id: String,
    val name: String,
    val icon: String,
    val color: Long,
    val forIncome: Boolean = false,
    val custom: Boolean = false,
) {
    /** The name to show. [name] of the built-in categories is English, for exports and the AI model. */
    val label: String get() = if (custom) name else tr(name)

    fun toMap(): Map<String, Any?> = mapOf(
        "id" to id, "name" to name, "icon" to icon, "color" to color, "forIncome" to forIncome,
    )

    companion object {
        fun fromMap(m: Map<String, Any?>): Category? {
            val id = m["id"] as? String ?: return null
            return Category(
                id = id,
                name = m["name"] as? String ?: "Custom",
                icon = m["icon"] as? String ?: "label",
                color = (m["color"] as? Number)?.toLong() ?: 0xFF607D8B,
                forIncome = m["forIncome"] as? Boolean ?: false,
                custom = true,
            )
        }
    }
}

object DefaultCategories {
    val other = Category("other", "Other", "more", 0xFF78909C)

    val expense = listOf(
        Category("food", "Food & Dining", "restaurant", 0xFFFF7043),
        Category("groceries", "Groceries", "cart", 0xFF66BB6A),
        Category("transport", "Transport", "car", 0xFF42A5F5),
        Category("bills", "Bills & Utilities", "bolt", 0xFFFFCA28),
        Category("rent", "Rent & Home", "home", 0xFF8D6E63),
        Category("shopping", "Shopping", "bag", 0xFFEC407A),
        Category("health", "Health", "health", 0xFFEF5350),
        Category("education", "Education", "school", 0xFF5C6BC0),
        Category("entertainment", "Entertainment", "movie", 0xFFAB47BC),
        Category("travel", "Travel", "flight", 0xFF26C6DA),
        Category("kids", "Kids & Family", "child", 0xFFFFA726),
        Category("gifts", "Gifts & Charity", "gift", 0xFFD4E157),
        Category("personal", "Personal Care", "spa", 0xFFF48FB1),
        other,
    )

    val income = listOf(
        Category("salary", "Salary", "work", 0xFF43A047, forIncome = true),
        Category("business", "Business", "store", 0xFF00897B, forIncome = true),
        Category("investment", "Investment", "trending", 0xFF1E88E5, forIncome = true),
        Category("gift_in", "Gift received", "gift", 0xFF7CB342, forIncome = true),
        Category("other_income", "Other income", "savings", 0xFF26A69A, forIncome = true),
    )

    val all = expense + income

    /** Icon keys a user can pick for a custom category. */
    val pickableIcons = listOf(
        "label", "restaurant", "cart", "car", "bolt", "home", "bag", "health", "school",
        "movie", "flight", "child", "gift", "spa", "work", "store", "trending", "savings",
        "pets", "fitness", "phone", "coffee", "build", "more",
    )

    val pickableColors = listOf(
        0xFFEF5350, 0xFFEC407A, 0xFFAB47BC, 0xFF7E57C2, 0xFF5C6BC0, 0xFF42A5F5,
        0xFF26C6DA, 0xFF26A69A, 0xFF66BB6A, 0xFFD4E157, 0xFFFFCA28, 0xFFFFA726,
        0xFFFF7043, 0xFF8D6E63, 0xFF78909C,
    )
}
