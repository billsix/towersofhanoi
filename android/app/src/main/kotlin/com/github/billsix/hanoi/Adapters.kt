package com.github.billsix.hanoi

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.github.billsix.hanoi.databinding.ItemHistoryBinding
import com.github.billsix.hanoi.databinding.ItemRebindingRowBinding
import com.github.billsix.hanoi.databinding.ItemRecipeBinding
import com.github.billsix.hanoi.databinding.ItemTextLineBinding
import com.github.billsix.hanoi.engine.Recipe
import com.github.billsix.hanoi.game.RebindingRow

/**
 * One line of the move history as the list shows it.
 *
 * @property number the position of the move, from 1.
 * @property text the engine line, `<number>. <from> -> <to>`.
 * @property isSelected whether this is the move being reviewed.
 */
data class HistoryItem(val number: Int, val text: String, val isSelected: Boolean)

/**
 * The move history: one fixed-width line per move; a tap reports the move number.
 *
 * @param onMoveChosen called with the number of a tapped move.
 */
class HistoryAdapter(private val onMoveChosen: (Int) -> Unit) :
    ListAdapter<HistoryItem, HistoryAdapter.Holder>(Difference) {
    /** Holds the view of one history line. */
    class Holder(val binding: ItemHistoryBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(ItemHistoryBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item: HistoryItem = getItem(position)
        holder.binding.historyLine.text = item.text
        holder.binding.historyLine.isActivated = item.isSelected
        holder.binding.historyLine.isSelected = item.isSelected
        holder.binding.historyLine.setOnClickListener { onMoveChosen(item.number) }
    }

    private object Difference : DiffUtil.ItemCallback<HistoryItem>() {
        override fun areItemsTheSame(oldItem: HistoryItem, newItem: HistoryItem): Boolean =
            oldItem.number == newItem.number

        override fun areContentsTheSame(oldItem: HistoryItem, newItem: HistoryItem): Boolean =
            oldItem == newItem
    }
}

/**
 * One saved recipe as the list shows it.
 *
 * @property recipe the recipe.
 * @property isEnabled whether its View and Apply buttons take a tap.
 */
data class RecipeItem(val recipe: Recipe, val isEnabled: Boolean)

/**
 * The saved recipes: the name, the disc and move counts, and a View and an Apply button.
 *
 * @param onView called with the name of the recipe whose View button was tapped.
 * @param onApply called with the name of the recipe whose Apply button was tapped.
 */
class RecipeAdapter(
    private val onView: (String) -> Unit,
    private val onApply: (String) -> Unit,
) : ListAdapter<RecipeItem, RecipeAdapter.Holder>(Difference) {
    /** Holds the views of one recipe. */
    class Holder(val binding: ItemRecipeBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(ItemRecipeBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item: RecipeItem = getItem(position)
        val recipe: Recipe = item.recipe
        val binding: ItemRecipeBinding = holder.binding
        val resources: android.content.res.Resources = binding.root.resources
        binding.recipeName.text = recipe.name
        binding.recipeSummary.text =
            resources.getString(
                R.string.recipe_summary,
                resources.getQuantityString(R.plurals.recipe_discs, recipe.discCount, recipe.discCount),
                resources.getQuantityString(R.plurals.recipe_moves, recipe.moves.size, recipe.moves.size),
                recipe.startPeg,
                recipe.goalPeg,
            )
        binding.recipeView.isEnabled = item.isEnabled
        binding.recipeApply.isEnabled = item.isEnabled
        binding.recipeView.contentDescription =
            resources.getString(R.string.recipe_view_description, recipe.name)
        binding.recipeApply.contentDescription =
            resources.getString(R.string.recipe_apply_description, recipe.name)
        binding.recipeView.setOnClickListener { onView(recipe.name) }
        binding.recipeApply.setOnClickListener { onApply(recipe.name) }
    }

    private object Difference : DiffUtil.ItemCallback<RecipeItem>() {
        override fun areItemsTheSame(oldItem: RecipeItem, newItem: RecipeItem): Boolean =
            oldItem.recipe.name == newItem.recipe.name

        override fun areContentsTheSame(oldItem: RecipeItem, newItem: RecipeItem): Boolean =
            oldItem == newItem
    }
}

/** One row of the rebinding pane. */
sealed interface DetailItem {
    /** A plain fixed-width line, at [index] in the list. */
    data class Line(val index: Int, val text: String) : DetailItem

    /** One move of the rebinding table, in labels on the left and on the pegs on the right. */
    data class TableRow(val row: RebindingRow, val isSelected: Boolean) : DetailItem
}

/**
 * The list of the rebinding pane. A table row holds the label move and the rebound move
 * of the same step, so the two columns scroll and select as one.
 *
 * @param onRowChosen called with the index of a tapped table row.
 */
class DetailAdapter(private val onRowChosen: (Int) -> Unit) :
    ListAdapter<DetailItem, RecyclerView.ViewHolder>(Difference) {
    private class LineHolder(val binding: ItemTextLineBinding) : RecyclerView.ViewHolder(binding.root)

    private class RowHolder(val binding: ItemRebindingRowBinding) : RecyclerView.ViewHolder(binding.root)

    override fun getItemViewType(position: Int): Int =
        when (getItem(position)) {
            is DetailItem.Line -> LINE_TYPE
            is DetailItem.TableRow -> ROW_TYPE
        }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater: LayoutInflater = LayoutInflater.from(parent.context)
        return if (viewType == LINE_TYPE) {
            LineHolder(ItemTextLineBinding.inflate(inflater, parent, false))
        } else {
            RowHolder(ItemRebindingRowBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val item: DetailItem = getItem(position)
        when (item) {
            is DetailItem.Line -> (holder as? LineHolder)?.binding?.textLine?.text = item.text
            is DetailItem.TableRow -> (holder as? RowHolder)?.let { bindRow(it.binding, item) }
        }
    }

    private fun bindRow(binding: ItemRebindingRowBinding, item: DetailItem.TableRow) {
        val row: RebindingRow = item.row
        val resources: android.content.res.Resources = binding.root.resources
        binding.rebindingLeft.text =
            resources.getString(R.string.rebinding_row_move, row.number, row.labelMove.from, row.labelMove.to)
        binding.rebindingRight.text =
            resources.getString(R.string.rebinding_row_move, row.number, row.reboundMove.from, row.reboundMove.to)
        binding.root.contentDescription =
            resources.getString(
                R.string.rebinding_row_description,
                row.number,
                row.labelMove.from,
                row.labelMove.to,
                row.reboundMove.from,
                row.reboundMove.to,
            )
        binding.root.isActivated = item.isSelected
        binding.root.isSelected = item.isSelected
        binding.root.setOnClickListener { onRowChosen(row.number - 1) }
    }

    private object Difference : DiffUtil.ItemCallback<DetailItem>() {
        override fun areItemsTheSame(oldItem: DetailItem, newItem: DetailItem): Boolean =
            when (oldItem) {
                is DetailItem.Line -> newItem is DetailItem.Line && oldItem.index == newItem.index
                is DetailItem.TableRow ->
                    newItem is DetailItem.TableRow && oldItem.row.number == newItem.row.number
            }

        override fun areContentsTheSame(oldItem: DetailItem, newItem: DetailItem): Boolean =
            oldItem == newItem
    }

    private companion object {
        const val LINE_TYPE: Int = 0
        const val ROW_TYPE: Int = 1
    }
}
