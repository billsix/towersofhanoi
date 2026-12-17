package com.github.billsix.hanoi

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Typeface
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.KeyEvent
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.Spinner
import android.widget.TableLayout
import android.widget.TableRow
import android.widget.TextView
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.graphics.Insets
import androidx.core.text.inSpans
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import com.github.billsix.hanoi.databinding.ActivityMainBinding
import com.github.billsix.hanoi.databinding.DialogCompareRecipesBinding
import com.github.billsix.hanoi.databinding.DialogDiscCountBinding
import com.github.billsix.hanoi.databinding.DialogHowToPlayBinding
import com.github.billsix.hanoi.databinding.DialogRecipeNameBinding
import com.github.billsix.hanoi.databinding.PartTabsBinding
import com.github.billsix.hanoi.engine.Binding
import com.github.billsix.hanoi.engine.CompareResult
import com.github.billsix.hanoi.engine.ComparisonSegment
import com.github.billsix.hanoi.engine.HistoryEntry
import com.github.billsix.hanoi.engine.Labelling
import com.github.billsix.hanoi.engine.Recipe
import com.github.billsix.hanoi.game.Detail
import com.github.billsix.hanoi.game.DetailKind
import com.github.billsix.hanoi.game.DialogState
import com.github.billsix.hanoi.game.GameSession
import com.github.billsix.hanoi.game.Pane
import com.github.billsix.hanoi.game.RebindingRow
import com.github.billsix.hanoi.game.Status
import com.github.billsix.hanoi.game.UiState

/**
 * The one screen of the app: the board, the relabel row, and the history, recipes and
 * rebinding panes. A tablet (`res/layout-sw600dp*`) shows the three panes together; a phone
 * (`res/layout`, `res/layout-land`) shows one at a time behind three tabs.
 *
 * The activity holds no game state. It draws the [UiState] of the [GameSession] kept by
 * [HanoiViewModel], passes every tap to that session, and shows the dialog the state
 * names. In its saved instance state it stores the session as text, from which the view
 * model rebuilds the game after the process ended.
 */
class MainActivity : AppCompatActivity() {
    private val viewModel: HanoiViewModel by viewModels()
    private lateinit var binding: ActivityMainBinding
    private lateinit var relabelButtons: List<Pair<Button, Labelling>>
    private lateinit var historyAdapter: HistoryAdapter
    private lateinit var recipeAdapter: RecipeAdapter
    private lateinit var detailAdapter: DetailAdapter
    private var shownDialog: AlertDialog? = null
    private var shownDialogState: DialogState? = null
    private var shownHistorySize: Int = 0

    private val session: GameSession
        get() = viewModel.session

    private val preferences: SharedPreferences
        get() = getPreferences(Context.MODE_PRIVATE)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        fitSystemBars()

        val isColdStart: Boolean = viewModel.start(savedInstanceState?.getString(KEY_SAVED_GAME))
        if (isColdStart && preferences.getBoolean(KEY_SHOW_HOW_TO_PLAY, true)) {
            session.showHowToPlay()
        }

        binding.board.boardView.onPegTapped = { pegNumber: Int -> session.tapPeg(pegNumber) }
        relabelButtons =
            listOf(
                binding.relabel.relabel123,
                binding.relabel.relabel132,
                binding.relabel.relabel213,
                binding.relabel.relabel231,
                binding.relabel.relabel312,
                binding.relabel.relabel321,
            ).zip(Labelling.entries)
        relabelButtons.forEach { (button: Button, labelling: Labelling) ->
            val labels: List<Int> = labelling.labels
            button.text = getString(R.string.relabel_choice, labels[0], labels[1], labels[2])
            button.contentDescription =
                getString(R.string.relabel_choice_description, labels[0], labels[1], labels[2])
            button.setOnClickListener { session.relabel(labelling) }
        }
        binding.tabs?.let { tabs: PartTabsBinding ->
            tabs.tabHistory.setOnClickListener { session.selectPane(Pane.HISTORY) }
            tabs.tabRecipes.setOnClickListener { session.selectPane(Pane.RECIPES) }
            tabs.tabRebinding.setOnClickListener { session.selectPane(Pane.REBINDING) }
        }

        historyAdapter = HistoryAdapter { moveNumber: Int -> session.reviewMove(moveNumber) }
        binding.historyPane.historyList.layoutManager = LinearLayoutManager(this)
        binding.historyPane.historyList.adapter = historyAdapter
        binding.historyPane.historyBack.setOnClickListener { session.backToCurrent() }

        recipeAdapter =
            RecipeAdapter(
                onView = { name: String -> session.viewRecipe(name) },
                onApply = { name: String -> session.applyRecipe(name) },
            )
        binding.recipesPane.recipesList.layoutManager = LinearLayoutManager(this)
        binding.recipesPane.recipesList.adapter = recipeAdapter
        binding.recipesPane.recipesSave.setOnClickListener { session.requestSave() }
        binding.recipesPane.recipesCompare.setOnClickListener { session.openCompare() }

        detailAdapter = DetailAdapter { index: Int -> session.selectRebindingRow(index) }
        binding.rebindingPane.rebindingList.layoutManager = LinearLayoutManager(this)
        binding.rebindingPane.rebindingList.adapter = detailAdapter
    }

    override fun onStart() {
        super.onStart()
        session.onChange = { render(session.state) }
        render(session.state)
    }

    override fun onStop() {
        session.onChange = null
        super.onStop()
    }

    override fun onDestroy() {
        shownDialog?.dismiss()
        shownDialog = null
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_SAVED_GAME, viewModel.savedText())
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean =
        when (item.itemId) {
            R.id.menuNewGame -> {
                session.requestNewGame()
                true
            }
            R.id.menuRestart -> {
                session.restartSameSize()
                true
            }
            R.id.menuHowToPlay -> {
                session.showHowToPlay()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }

    /** The keyboard move: a peg label picks the source, the next one moves; Esc cancels. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean =
        when (keyCode) {
            KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_NUMPAD_1 -> tapLabel(1)
            KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_NUMPAD_2 -> tapLabel(2)
            KeyEvent.KEYCODE_3, KeyEvent.KEYCODE_NUMPAD_3 -> tapLabel(3)
            KeyEvent.KEYCODE_ESCAPE -> {
                session.cancelSelection()
                true
            }
            else -> super.onKeyDown(keyCode, event)
        }

    private fun tapLabel(label: Int): Boolean {
        session.tapLabel(label)
        return true
    }

    /**
     * Keeps the content clear of the status bar, the navigation bar and a display cutout,
     * and gives the bar icons the contrast of the day or night background.
     */
    private fun fitSystemBars() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view: View, insets: WindowInsetsCompat ->
            val bars: Insets =
                insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
                )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        val isNight: Boolean =
            resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
                Configuration.UI_MODE_NIGHT_YES
        val controller: WindowInsetsControllerCompat =
            WindowCompat.getInsetsController(window, binding.root)
        controller.isAppearanceLightStatusBars = !isNight
        controller.isAppearanceLightNavigationBars = !isNight
    }

    private fun render(state: UiState) {
        renderBoard(state)
        renderRelabel(state)
        renderPanes(state)
        renderHistory(state)
        renderRecipes(state)
        renderDetail(state)
        syncDialog(state.dialog)
    }

    private fun renderBoard(state: UiState) {
        val review: Int? = state.reviewCount
        binding.board.goal.text = state.goalText
        binding.board.moveCounter.text =
            if (review == null) {
                getString(R.string.move_counter, state.history.size, state.optimalMoveCount)
            } else {
                getString(R.string.move_counter_review, review, state.history.size, state.optimalMoveCount)
            }
        binding.board.boardView.show(state.board, state.selectedPeg, state.targetPegs)
        binding.board.validMoves.text = state.validMovesText ?: getString(R.string.valid_moves_review)
        val status: Status = state.status
        val isError: Boolean = status is Status.EngineMessage && status.isError
        binding.board.status.text = statusText(status)
        binding.board.status.setTextColor(
            ContextCompat.getColor(this, if (isError) R.color.text_error else R.color.text_primary),
        )
    }

    private fun statusText(status: Status): String =
        when (status) {
            Status.Idle -> getString(R.string.status_idle)
            is Status.FromSelected -> getString(R.string.status_from_selected, status.label)
            is Status.Moved -> getString(R.string.status_moved, status.fromLabel, status.toLabel)
            is Status.EngineMessage -> status.text
            is Status.Reviewing -> getString(R.string.status_reviewing, status.count, status.total)
            is Status.EmptyPegInReview -> getString(R.string.status_empty_peg_in_review, status.label)
            is Status.Applied ->
                resources.getQuantityString(
                    R.plurals.status_applied,
                    status.moveCount,
                    status.name,
                    status.moveCount,
                )
            Status.Solved -> getString(R.string.status_solved)
            Status.LockedUntilFirstWin -> getString(R.string.status_locked)
        }

    /** The six labellings: the current one marked, all dimmed until the first win. */
    private fun renderRelabel(state: UiState) {
        binding.relabel.relabelCaption.setText(
            if (state.tierTwoUnlocked) R.string.relabel_caption else R.string.relabel_caption_locked,
        )
        relabelButtons.forEach { (button: Button, labelling: Labelling) ->
            val isCurrent: Boolean = labelling == state.labelling
            button.isEnabled = state.tierTwoUnlocked
            button.isActivated = isCurrent
            button.isSelected = isCurrent
        }
    }

    /** On a phone, shows the chosen pane and marks its tab; a tablet shows every pane. */
    private fun renderPanes(state: UiState) {
        val tabs: PartTabsBinding = binding.tabs ?: return
        val buttons: List<Pair<Button, Pane>> =
            listOf(
                tabs.tabHistory to Pane.HISTORY,
                tabs.tabRecipes to Pane.RECIPES,
                tabs.tabRebinding to Pane.REBINDING,
            )
        buttons.forEach { (button: Button, pane: Pane) ->
            button.isActivated = pane == state.pane
            button.isSelected = pane == state.pane
        }
        binding.historyPane.root.isVisible = state.pane == Pane.HISTORY
        binding.recipesPane.root.isVisible = state.pane == Pane.RECIPES
        binding.rebindingPane.root.isVisible = state.pane == Pane.REBINDING
    }

    private fun renderHistory(state: UiState) {
        val history: List<HistoryEntry> = state.history
        val review: Int? = state.reviewCount
        binding.historyPane.historyHeader.text =
            resources.getQuantityString(
                R.plurals.history_header,
                history.size,
                history.size,
                state.optimalMoveCount,
            )
        binding.historyPane.historyEmpty.isVisible = history.isEmpty()
        binding.historyPane.historyBack.isEnabled = review != null
        val items: List<HistoryItem> =
            history.map { entry: HistoryEntry ->
                HistoryItem(entry.number, entry.text, isSelected = entry.number == review)
            }
        val hasGrown: Boolean = history.size > shownHistorySize
        shownHistorySize = history.size
        historyAdapter.submitList(items) {
            if (hasGrown && review == null) {
                binding.historyPane.historyList.scrollToPosition(items.lastIndex)
            }
        }
    }

    private fun renderRecipes(state: UiState) {
        binding.recipesPane.recipesHint.setText(
            if (!state.tierTwoUnlocked) {
                R.string.recipes_hint_locked
            } else if (state.recipes.isEmpty()) {
                R.string.recipes_hint_empty
            } else {
                R.string.recipes_hint_some
            },
        )
        binding.recipesPane.recipesSave.isEnabled = state.canSave
        binding.recipesPane.recipesCompare.isEnabled = state.canCompare
        recipeAdapter.submitList(
            state.recipes.map { recipe: Recipe -> RecipeItem(recipe, state.tierTwoUnlocked) },
        )
    }

    private fun renderDetail(state: UiState) {
        val detail: Detail = state.detail
        val table: Detail.Rebinding? = detail as? Detail.Rebinding
        binding.rebindingPane.rebindingTitle.text = detailTitle(detail)
        binding.rebindingPane.rebindingIntro.text = detailIntro(detail, state.tierTwoUnlocked)
        binding.rebindingPane.rebindingIntro.isVisible = detail !is Detail.Lines
        binding.rebindingPane.rebindingHeaders.isVisible = table != null
        binding.rebindingPane.rebindingKeyRow.isVisible = table != null
        binding.rebindingPane.rebindingLeftHeader.text =
            table?.leftHeader ?: getString(R.string.rebinding_left_header_recipe)
        binding.rebindingPane.rebindingKey.text =
            table?.bindings.orEmpty().joinToString("\n") { entry: Binding ->
                getString(
                    if (entry.label in table?.markedLabels.orEmpty()) {
                        R.string.rebinding_key_marked
                    } else {
                        R.string.rebinding_key_unmarked
                    },
                    entry.label,
                    entry.peg,
                )
            }
        binding.rebindingPane.rebindingFooter.text =
            when (detail) {
                Detail.None, is Detail.Lines -> ""
                is Detail.Rebinding ->
                    detail.stoppedMessage
                        ?: if (detail.kind == DetailKind.APPLY_REBINDING) getString(R.string.rebinding_done) else ""
            }
        detailAdapter.submitList(
            when (detail) {
                Detail.None -> emptyList()
                is Detail.Lines ->
                    detail.lines.mapIndexed { index: Int, line: String -> DetailItem.Line(index, line) }
                is Detail.Rebinding ->
                    detail.rows.mapIndexed { index: Int, row: RebindingRow ->
                        DetailItem.TableRow(row, isSelected = index == detail.selectedRow)
                    }
            },
        )
    }

    private fun detailTitle(detail: Detail): String =
        when (detail) {
            Detail.None -> getString(R.string.rebinding_title)
            is Detail.Lines -> getString(titleOf(detail.kind), detail.recipeName)
            is Detail.Rebinding -> getString(titleOf(detail.kind), detail.recipeName.orEmpty())
        }

    private fun titleOf(kind: DetailKind): Int =
        when (kind) {
            DetailKind.MOVE_REBINDING -> R.string.rebinding_title_move
            DetailKind.APPLY_REBINDING -> R.string.rebinding_title_apply
            DetailKind.VIEW_REBINDING -> R.string.rebinding_title_view
            DetailKind.VIEW_STEPS -> R.string.rebinding_title_steps
            DetailKind.APPLY_LOG -> R.string.rebinding_title_log
        }

    private fun detailIntro(detail: Detail, isUnlocked: Boolean): String =
        when (detail) {
            Detail.None ->
                getString(if (isUnlocked) R.string.rebinding_hint_empty else R.string.rebinding_hint_locked)
            is Detail.Lines -> ""
            is Detail.Rebinding ->
                getString(
                    if (detail.kind == DetailKind.MOVE_REBINDING) {
                        R.string.rebinding_intro_move
                    } else {
                        R.string.rebinding_intro_recipe
                    },
                )
        }

    /** Makes the dialog on screen the one [state] names, or none. */
    private fun syncDialog(state: DialogState?) {
        val isUpToDate: Boolean =
            state == shownDialogState && (state == null || shownDialog?.isShowing == true)
        if (isUpToDate) {
            return
        }
        shownDialog?.dismiss()
        shownDialogState = state
        shownDialog = state?.let { open: DialogState -> buildDialog(open).also { it.show() } }
    }

    private fun buildDialog(state: DialogState): AlertDialog {
        val builder: AlertDialog.Builder =
            AlertDialog.Builder(this).setOnCancelListener { session.dismissDialog() }
        when (state) {
            is DialogState.HowToPlay -> buildHowToPlay(builder, state)
            is DialogState.ChooseDiscCount -> buildChooseDiscCount(builder, state)
            is DialogState.OfferSave ->
                builder
                    .setTitle(R.string.dialog_offer_save_title)
                    .setMessage(R.string.dialog_offer_save_message)
                    .setPositiveButton(R.string.dialog_offer_save_yes) { _, _ -> session.answerOfferSave(save = true) }
                    .setNegativeButton(R.string.dialog_offer_save_no) { _, _ -> session.answerOfferSave(save = false) }
                    .setNeutralButton(R.string.dialog_cancel) { _, _ -> session.dismissDialog() }
            is DialogState.NameRecipe -> buildNameRecipe(builder, state)
            is DialogState.ConfirmTruncate ->
                builder
                    .setTitle(R.string.dialog_truncate_title)
                    .setMessage(truncateMessage(state))
                    .setPositiveButton(R.string.dialog_yes) { _, _ -> session.confirmTruncate() }
                    .setNegativeButton(R.string.dialog_no) { _, _ -> session.dismissDialog() }
            is DialogState.Win ->
                builder
                    .setTitle(R.string.dialog_win_title)
                    .setMessage(state.lines.joinToString("\n"))
                    .setPositiveButton(R.string.dialog_got_it) { _, _ -> session.dismissDialog() }
            is DialogState.CompareRecipes -> buildCompareRecipes(builder, state)
        }
        return builder.create()
    }

    private fun buildHowToPlay(builder: AlertDialog.Builder, state: DialogState.HowToPlay) {
        val content: DialogHowToPlayBinding = DialogHowToPlayBinding.inflate(layoutInflater)
        content.howToPlayText.text = state.text
        content.howToPlayDontShow.isChecked = !preferences.getBoolean(KEY_SHOW_HOW_TO_PLAY, true)
        builder
            .setTitle(R.string.dialog_how_to_play_title)
            .setView(content.root)
            .setPositiveButton(R.string.dialog_got_it) { _, _ ->
                preferences.edit {
                    putBoolean(KEY_SHOW_HOW_TO_PLAY, !content.howToPlayDontShow.isChecked)
                }
                session.dismissDialog()
            }
    }

    private fun buildChooseDiscCount(builder: AlertDialog.Builder, state: DialogState.ChooseDiscCount) {
        val content: DialogDiscCountBinding = DialogDiscCountBinding.inflate(layoutInflater)
        content.discCountPicker.minValue = state.minimum
        content.discCountPicker.maxValue = state.maximum
        content.discCountPicker.value = state.current
        content.discCountPicker.wrapSelectorWheel = false
        val startButtons: List<Int> = listOf(R.id.startPeg1, R.id.startPeg2, R.id.startPeg3)
        val goalButtons: List<Int> = listOf(R.id.goalPeg1, R.id.goalPeg2, R.id.goalPeg3)
        content.startPegGroup.check(startButtons[state.startPeg - 1])
        content.goalPegGroup.check(goalButtons[state.goalPeg - 1])
        state.reason?.let { reason: String ->
            content.newGameReason.text = reason
            content.newGameReason.visibility = View.VISIBLE
        }
        builder
            .setTitle(R.string.dialog_new_game_title)
            .setMessage(R.string.dialog_new_game_message)
            .setView(content.root)
            .setPositiveButton(R.string.dialog_new_game_start) { _, _ ->
                content.discCountPicker.clearFocus()
                session.chooseDiscCount(
                    content.discCountPicker.value,
                    startPeg = startButtons.indexOf(content.startPegGroup.checkedRadioButtonId) + 1,
                    goalPeg = goalButtons.indexOf(content.goalPegGroup.checkedRadioButtonId) + 1,
                )
            }
            .setNegativeButton(R.string.dialog_cancel) { _, _ -> session.dismissDialog() }
    }

    private fun buildNameRecipe(builder: AlertDialog.Builder, state: DialogState.NameRecipe) {
        val content: DialogRecipeNameBinding = DialogRecipeNameBinding.inflate(layoutInflater)
        content.recipeNameField.setText(state.defaultName)
        content.recipeNameField.setSelection(state.defaultName.length)
        builder
            .setTitle(R.string.dialog_name_recipe_title)
            .setView(content.root)
            .setPositiveButton(R.string.dialog_name_recipe_save) { _, _ ->
                session.confirmRecipeName(content.recipeNameField.text.toString())
            }
            .setNegativeButton(R.string.dialog_cancel) { _, _ -> session.dismissDialog() }
    }

    /**
     * The recipe comparison: two choosers over the renaming table, the two recipes' moves as the
     * two columns of one table (a tap selects the step in both), and the selected step renamed.
     * Every peg number is in the colour of its colour label, so a peg of the first recipe and its
     * image share a colour.
     */
    private fun buildCompareRecipes(builder: AlertDialog.Builder, state: DialogState.CompareRecipes) {
        val content: DialogCompareRecipesBinding = DialogCompareRecipesBinding.inflate(layoutInflater)
        val choosers: List<Spinner> = listOf(content.compareFirst, content.compareSecond)
        for (chooser: Spinner in choosers) {
            chooser.adapter =
                ArrayAdapter(this, android.R.layout.simple_spinner_item, state.names).also {
                    it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                }
        }
        content.compareFirst.setSelection(state.names.indexOf(state.first))
        content.compareSecond.setSelection(state.names.indexOf(state.second))
        val onChoose: AdapterView.OnItemSelectedListener =
            object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    session.chooseCompared(
                        state.names[content.compareFirst.selectedItemPosition],
                        state.names[content.compareSecond.selectedItemPosition],
                    )
                }

                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }
        for (chooser: Spinner in choosers) {
            chooser.onItemSelectedListener = onChoose
        }
        showComparison(content, listOf(state.first, state.second), state.result)
        builder
            .setTitle(R.string.dialog_compare_title)
            .setView(content.root)
            .setPositiveButton(R.string.dialog_close) { _, _ -> session.dismissDialog() }
    }

    /** Fills the comparison dialog from [result] of the recipes [names], or the engine's message. */
    private fun showComparison(
        content: DialogCompareRecipesBinding,
        names: List<String>,
        result: CompareResult,
    ) {
        val compared: CompareResult.Compared? = result as? CompareResult.Compared
        val shown: Boolean = compared != null
        content.compareRenamingLabel.isVisible = shown
        content.compareRenaming.isVisible = shown
        content.compareVariables.isVisible = shown
        content.compareMoves.isVisible = shown
        content.compareStep.isVisible = shown
        content.compareSummary.isVisible = shown
        if (compared == null) {
            content.compareHeading.text = result.lines.joinToString("\n")
            return
        }
        content.compareHeading.text = compared.heading

        fun cell(text: CharSequence, bold: Boolean = false): TextView =
            TextView(this).apply {
                this.text = text
                setPadding(0, 0, resources.getDimensionPixelSize(R.dimen.gap), 0)
                typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.MONOSPACE
            }

        fun headerRow(table: TableLayout) {
            table.addView(TableRow(this).apply { names.forEach { name: String -> addView(cell(name, bold = true)) } })
        }

        content.compareRenaming.removeAllViews()
        headerRow(content.compareRenaming)
        for (row: List<ComparisonSegment> in compared.renamingRows) {
            content.compareRenaming.addView(
                TableRow(this).apply { row.forEach { segment: ComparisonSegment -> addView(cell(coloured(listOf(segment)))) } },
            )
        }
        content.compareBindings.removeAllViews()
        headerRow(content.compareBindings)
        for (row: List<ComparisonSegment> in compared.bindingRows) {
            content.compareBindings.addView(
                TableRow(this).apply { row.forEach { segment: ComparisonSegment -> addView(cell(coloured(listOf(segment)))) } },
            )
        }
        // The renaming in the first recipe's letters, one "I -> T" line per role.
        content.compareRebindings.text =
            compared.rebindingRows
                .map { row: List<ComparisonSegment> -> coloured(listOf(row[0], ComparisonSegment(" -> ", 0), row[1])) }
                .reduceOrNull { text: CharSequence, line: CharSequence -> TextUtils.concat(text, "\n", line) }
        content.compareMoves.removeAllViews()
        headerRow(content.compareMoves)
        val rows: List<TableRow> =
            compared.firstMoves.zip(compared.secondMoves).map {
                (left: List<ComparisonSegment>, right: List<ComparisonSegment>) ->
                TableRow(this).apply {
                    // Pale when selected, with dark plain text, so the label colours read.
                    setBackgroundResource(R.drawable.bg_compare_row)
                    minimumHeight = resources.getDimensionPixelSize(R.dimen.touch_target)
                    for (segments: List<ComparisonSegment> in listOf(left, right)) {
                        addView(
                            cell(coloured(segments)).apply {
                                setTextColor(ContextCompat.getColorStateList(this@MainActivity, R.color.compare_row_text))
                            },
                        )
                    }
                }
            }

        fun select(index: Int) {
            rows.forEachIndexed { i: Int, row: TableRow -> row.isActivated = i == index }
            content.compareStep.text = coloured(compared.steps[index])
        }
        rows.forEachIndexed { index: Int, row: TableRow ->
            row.setOnClickListener { select(index) }
            content.compareMoves.addView(row)
        }
        content.compareSummary.text = compared.summary
        if (rows.isNotEmpty()) {
            select(0)
        }
    }

    /** [segments] joined, each peg number coloured and bold in its colour label's colour. */
    private fun coloured(segments: List<ComparisonSegment>): CharSequence {
        val labelColours: List<Int> =
            listOf(R.color.label_1, R.color.label_2, R.color.label_3).map { id: Int ->
                ContextCompat.getColor(this, id)
            }
        val text: SpannableStringBuilder = SpannableStringBuilder()
        for (segment: ComparisonSegment in segments) {
            if (segment.colourLabel == 0) {
                text.append(segment.text)
            } else {
                text.inSpans(
                    ForegroundColorSpan(labelColours[segment.colourLabel - 1]),
                    StyleSpan(Typeface.BOLD),
                ) {
                    append(segment.text)
                }
            }
        }
        return text
    }

    private fun truncateMessage(state: DialogState.ConfirmTruncate): String =
        if (state.keep + 1 == state.total) {
            getString(R.string.dialog_truncate_one, state.keep, state.total)
        } else {
            getString(R.string.dialog_truncate_many, state.keep, state.keep + 1, state.total)
        }

    private companion object {
        const val KEY_SAVED_GAME: String = "saved_game"
        const val KEY_SHOW_HOW_TO_PLAY: String = "show_how_to_play_on_start"
    }
}
