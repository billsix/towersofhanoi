// Copyright (c) 2026 William Emerison Six -- GNU GPL v2 or later.
//
// Recipes -- saved sequences of moves, the C++ port of the canonical Python
// `recipe.py`. Recipes are stored in DEFAULT-label space (1-indexed physical
// peg numbers), so a recipe is independent of the labelling active when it was
// captured. At replay time the stored values are reinterpreted as labels under
// the CURRENT labelling -- the relabel-and-replay teaching moment. Kept in sync
// with the Python (the behaviour oracle); do not diverge.
#pragma once

#include "model.hpp"
#include "presenter.hpp"

#include <algorithm>
#include <array>
#include <cstddef>
#include <map>
#include <optional>
#include <string>
#include <vector>

namespace hanoi {

// A saved move sequence in default-label space (each pair is 1-indexed
// from,to), with the 1-indexed pegs its game started and ended on (shown only;
// apply never remaps by them).
struct Recipe {
  std::string name;
  int disk_count;
  std::vector<std::array<int, 2>> default_moves;
  int start_peg = 1;
  int goal_peg = 3;
};

// The default name for saving `game`'s solution (feature-spec §4.5): its disk
// count and its 1-indexed start and goal pegs.
inline std::string default_recipe_name(const Game& game) {
  return default_recipe_name(game.num_disks(),
                             game.start_peg() + 1,
                             game.goal_peg() + 1);
}

TEST_CASE("default_recipe_name(game) names the game's pegs") {
  CHECK(default_recipe_name(Game{2}) == "solve-2-1to3");
  CHECK(default_recipe_name(*Game::with_pegs(3, 1, 2)) == "solve-3-2to3");
}

// Frontend-side log of moves, in default-label space (1-indexed physical pegs).
class Recorder {
 public:
  void record(int from_default, int to_default) {
    moves_.push_back({from_default, to_default});
  }
  void reset() { moves_.clear(); }
  // Keep only the first `count` recorded moves, dropping the rest.
  void truncate(std::size_t count) {
    if (count < moves_.size()) {
      moves_.resize(count);
    }
  }
  [[nodiscard]] const std::vector<std::array<int, 2>>& moves() const {
    return moves_;
  }
  [[nodiscard]] Recipe to_recipe(const std::string& name,
                                 int disk_count) const {
    return Recipe{name, disk_count, moves_};
  }
  // Freeze the moves of `game` into a recipe that records its disk count and
  // its start and goal pegs.
  [[nodiscard]] Recipe to_recipe(const std::string& name,
                                 const Game& game) const {
    return Recipe{name,
                  game.num_disks(),
                  moves_,
                  game.start_peg() + 1,
                  game.goal_peg() + 1};
  }

 private:
  std::vector<std::array<int, 2>> moves_;
};

// Tests live beside the code (doctest), each right after the class/function it
// tests; -DDOCTEST_CONFIG_DISABLE compiles them out of the GUI binaries.
// doctest is already included via model.hpp above. Mirrors
// python/tests/test_recipe.py.
TEST_CASE("Recorder logs default-space moves and freezes them into a recipe") {
  Recorder rec;
  rec.record(1, 3);
  rec.record(1, 2);
  const Recipe recipe = rec.to_recipe("two-moves", 2);
  CHECK(recipe.name == "two-moves");
  CHECK(recipe.disk_count == 2);
  CHECK(recipe.default_moves ==
        std::vector<std::array<int, 2>>{{1, 3}, {1, 2}});
  const Recipe centre = rec.to_recipe("centre", *Game::with_pegs(2, 1, 0));
  CHECK(centre.start_peg == 2);
  CHECK(centre.goal_peg == 1);
  rec.reset();  // the recorder empties; the frozen recipe keeps its moves
  CHECK(rec.moves().empty());
  CHECK(recipe.default_moves ==
        std::vector<std::array<int, 2>>{{1, 3}, {1, 2}});
}

TEST_CASE("Recorder::truncate keeps only the first moves") {
  Recorder rec;
  rec.record(1, 3);
  rec.record(1, 2);
  rec.record(3, 2);
  rec.truncate(1);
  CHECK(rec.moves() == std::vector<std::array<int, 2>>{{1, 3}});
  rec.truncate(5);  // more than recorded: unchanged
  CHECK(rec.moves().size() == 1);
}

// Replay recorded moves (default-label space, 1-indexed physical pegs, as a
// Recorder stores them) on a fresh game: the board after those moves. This is
// how a front-end shows "the board as it was after move k" when the student
// reviews the move history. Empty if a move is illegal at its point in the
// replay.
// `start_peg`/`goal_peg` are the game's own (0-indexed); empty also if they are
// not a valid pair.
inline std::optional<Game> replay_default_moves(
    int num_disks,
    int start_peg,
    int goal_peg,
    const std::vector<std::array<int, 2>>& moves) {
  std::optional<Game> fresh = Game::with_pegs(num_disks, start_peg, goal_peg);
  if (!fresh) {
    return std::nullopt;
  }
  Game game = *fresh;
  for (const std::array<int, 2>& m : moves) {
    const Move physical{m[0] - 1, m[1] - 1};
    const std::vector<Move> legal = game.move_options();
    const bool ok =
        std::any_of(legal.begin(), legal.end(), [&](const Move& option) {
          return option.from_peg == physical.from_peg &&
                 option.to_peg == physical.to_peg;
        });
    if (!ok) {
      return std::nullopt;
    }
    game.apply(physical);
  }
  return game;
}

TEST_CASE("replay_default_moves rebuilds the board after the given moves") {
  const std::optional<Game> game =
      replay_default_moves(2, 0, 2, {{1, 2}, {1, 3}});
  REQUIRE(game.has_value());
  CHECK(game->towers()[1] == std::vector<int>{1});
  CHECK(game->towers()[2] == std::vector<int>{2});
  CHECK(game->current_moves() == 2);
  CHECK_FALSE(replay_default_moves(2, 0, 2, {{2, 3}}).has_value());  // empty
  const std::optional<Game> centre = replay_default_moves(1, 1, 0, {{2, 1}});
  REQUIRE(centre.has_value());
  CHECK(centre->check_win_condition());  // started on peg 2, won on peg 1
}

// In-memory recipe store keyed by name (std::map keeps names() sorted, like the
// Python).
class RecipeRegistry {
 public:
  void save(const Recipe& r) { by_name_[r.name] = r; }
  [[nodiscard]] const Recipe* get(const std::string& name) const {
    const auto it = by_name_.find(name);
    return it == by_name_.end() ? nullptr : &it->second;
  }
  [[nodiscard]] std::vector<std::string> names() const {
    std::vector<std::string> out;
    for (const auto& kv : by_name_) {
      out.push_back(kv.first);
    }
    return out;
  }
  [[nodiscard]] std::size_t size() const { return by_name_.size(); }

 private:
  std::map<std::string, Recipe> by_name_;
};

TEST_CASE("RecipeRegistry stores by name, sorted, replacing on re-save") {
  RecipeRegistry reg;
  reg.save(Recipe{"foo", 2, {{1, 3}}});
  CHECK(reg.get("foo") != nullptr);
  CHECK(reg.get("bar") == nullptr);
  CHECK(reg.size() == 1);
  reg.save(Recipe{"foo", 3, {{1, 2}}});  // same name overwrites
  CHECK(reg.get("foo")->default_moves ==
        std::vector<std::array<int, 2>>{{1, 2}});
  CHECK(reg.size() == 1);
  reg.save(Recipe{"zebra", 2, {}});
  reg.save(Recipe{"alpha", 2, {}});
  CHECK(reg.names() ==
        std::vector<std::string>{"alpha", "foo", "zebra"});  // std::map sorts
}

// One replayed move's outcome.
struct StepResult {
  int from_label;
  int to_label;
  std::optional<int> from_peg;
  std::optional<int> to_peg;
  std::optional<std::string> error;
  [[nodiscard]] bool ok() const { return !error.has_value(); }
};

namespace detail {
inline std::string explain_illegal(const Game& game,
                                   int from_peg,
                                   int to_peg,
                                   int from_label,
                                   int to_label) {
  const std::string step = "recipe move '" + std::to_string(from_label) +
                           " -> " + std::to_string(to_label) + "'";
  if (game.towers()[from_peg].empty()) {
    return step + ": peg " + std::to_string(from_label) + " (physical " +
           std::to_string(from_peg + 1) + ") is empty.";
  }
  if (!game.towers()[to_peg].empty() &&
      game.towers()[from_peg].back() > game.towers()[to_peg].back()) {
    return step + ": would put a larger disc on a smaller one.";
  }
  return step + ": illegal in current state.";
}
}  // namespace detail

// Replay `recipe` against `game` under `labelling`, reinterpreting the stored
// default-space values as labels under `labelling`. Stops after the first
// failure (like the Python). No disk-count check -- a small recipe may
// legitimately apply to a larger game.
inline std::vector<StepResult> apply(const Recipe& recipe,
                                     Game& game,
                                     Labelling labelling) {
  std::vector<StepResult> results;
  for (const std::array<int, 2>& mv : recipe.default_moves) {
    const int from_label = mv[0];
    const int to_label = mv[1];
    const std::optional<std::array<int, 2>> physical =
        labels_to_towers(labelling, from_label, to_label);
    if (!physical) {
      results.push_back({from_label,
                         to_label,
                         std::nullopt,
                         std::nullopt,
                         "Recipe move '" + std::to_string(from_label) + " -> " +
                             std::to_string(to_label) +
                             "' uses a label that doesn't exist under the "
                             "current labelling."});
      return results;
    }
    const int fp = (*physical)[0];
    const int tp = (*physical)[1];
    bool legal = false;
    for (const Move& m : game.move_options()) {
      if (m.from_peg == fp && m.to_peg == tp) {
        legal = true;
        break;
      }
    }
    if (!legal) {
      results.push_back(
          {from_label,
           to_label,
           fp,
           tp,
           detail::explain_illegal(game, fp, tp, from_label, to_label)});
      return results;
    }
    game.apply(Move{fp, tp});
    results.push_back({from_label, to_label, fp, tp, std::nullopt});
  }
  return results;
}

TEST_CASE(
    "apply replays a default-space recipe and wins under the default "
    "labelling") {
  const Recipe recipe{"solve2", 2, {{1, 2}, {1, 3}, {2, 3}}};
  Game game{2};
  const std::vector<StepResult> results =
      apply(recipe, game, Labelling::OneTwoThree);
  CHECK(results.size() == 3);
  for (const StepResult& r : results) {
    CHECK(r.ok());
  }
  CHECK(game.check_win_condition());
  CHECK(game.towers()[2] == std::vector<int>{2, 1});
}

TEST_CASE(
    "apply through a relabelling solves the sub-problem (the teaching "
    "moment)") {
  // A 2-disk solution captured in default space, replayed onto a 3-disk game
  // under OneThreeTwo: it moves the top two disks off peg 0 onto peg 1.
  const Recipe recipe{"solve2", 2, {{1, 2}, {1, 3}, {2, 3}}};
  Game game{3};
  const std::vector<StepResult> results =
      apply(recipe, game, Labelling::OneThreeTwo);
  for (const StepResult& r : results) {
    CHECK(r.ok());
  }
  CHECK(game.towers()[0] == std::vector<int>{3});
  CHECK(game.towers()[1] == std::vector<int>{2, 1});
  CHECK(game.current_moves() == 3);
}

TEST_CASE("apply stops at the first illegal move with an explanation") {
  const Recipe recipe{"too-big", 2, {{1, 2}, {1, 3}, {2, 3}}};
  Game game{1};  // only one disk: the second move has an empty source
  const std::vector<StepResult> results =
      apply(recipe, game, Labelling::OneTwoThree);
  REQUIRE(results.size() == 2);
  CHECK(results[0].ok());
  CHECK_FALSE(results[1].ok());
  REQUIRE(results[1].error.has_value());
  CHECK(results[1].error->find("is empty") != std::string::npos);
}

// Map each recipe label 1..3 to the 1-indexed physical peg it resolves to under
// `labelling` (identity under OneTwoThree). Used to SHOW the label->peg
// rebinding.
inline std::array<std::array<int, 2>, 3> rebinding(Labelling labelling) {
  std::array<std::array<int, 2>, 3> pairs{};
  for (int i = 0; i < 3; ++i) {
    const int label = i + 1;
    // The label's physical peg, 1-based; a label in 1..3 always resolves.
    pairs[i] = {label, *label_to_tower(labelling, label) + 1};
  }
  return pairs;
}

TEST_CASE(
    "rebinding maps each label to the peg it sits on (identity by default)") {
  CHECK(rebinding(Labelling::OneTwoThree) ==
        std::array<std::array<int, 2>, 3>{{{1, 1}, {2, 2}, {3, 3}}});
  CHECK(rebinding(Labelling::OneThreeTwo) ==
        std::array<std::array<int, 2>, 3>{{{1, 1}, {2, 3}, {3, 2}}});
}

// Rewrite each (from_label, to_label) move onto the 1-indexed physical pegs it
// lands on under `labelling`. Pure (no game state); identity under OneTwoThree.
// The C++ port of the Python `rebound_moves` -- the right-hand panel of the
// three-panel rebinding view (both the recipe's stored moves and a single typed
// move).
inline std::vector<std::array<int, 2>> rebound_moves(
    const std::vector<std::array<int, 2>>& moves,
    Labelling labelling) {
  std::vector<std::array<int, 2>> out;
  out.reserve(moves.size());
  for (const std::array<int, 2>& mv : moves) {
    // The physical peg each label sits on, 1-based: {from, to}. Labels are
    // 1..3, so they always resolve.
    out.push_back({*label_to_tower(labelling, mv[0]) + 1,
                   *label_to_tower(labelling, mv[1]) + 1});
  }
  return out;
}

TEST_CASE(
    "rebound_moves rewrites label moves onto current pegs (identity by "
    "default)") {
  const std::vector<std::array<int, 2>> moves{{1, 2}, {1, 3}, {2, 3}};
  CHECK(rebound_moves(moves, Labelling::OneTwoThree) == moves);
  CHECK(rebound_moves(moves, Labelling::OneThreeTwo) ==
        std::vector<std::array<int, 2>>{{1, 3}, {1, 2}, {3, 2}});
}

// Render the three aligned text columns -- the C++ port of the Python
// `format_rebinding_table`, the text form of the GUI's three-panel rebinding
// view: `<left_header> | Rebinding (label -> peg) | Rebound (physical pegs)`.
// Empty under the default labelling. The GUIs build their own widget columns
// from rebinding()/rebound_moves(); this text form matches the oracle and is
// available to any text/CLI front-end.
inline std::vector<std::string> format_rebinding_table(
    const std::vector<std::array<int, 2>>& moves,
    Labelling labelling,
    const std::string& left_header = "Recipe (its labels)") {
  std::vector<std::string> lines;
  if (labelling == Labelling::OneTwoThree) {
    return lines;
  }
  std::vector<std::string> left;
  std::vector<std::string> mid;
  std::vector<std::string> right;
  for (std::size_t i = 0; i < moves.size(); ++i) {
    left.push_back(std::to_string(i + 1) + ": " + std::to_string(moves[i][0]) +
                   " -> " + std::to_string(moves[i][1]));
  }
  for (const std::array<int, 2>& p : rebinding(labelling)) {
    mid.push_back("label " + std::to_string(p[0]) + " -> peg " +
                  std::to_string(p[1]));
  }
  const std::vector<std::array<int, 2>> rb = rebound_moves(moves, labelling);
  for (std::size_t i = 0; i < rb.size(); ++i) {
    right.push_back(std::to_string(i + 1) + ": " + std::to_string(rb[i][0]) +
                    " -> " + std::to_string(rb[i][1]));
  }
  const std::string lhdr = left_header;
  const std::string mhdr = "Rebinding";
  const std::string rhdr = "Rebound (pegs)";
  std::size_t lw = lhdr.size();
  for (const std::string& s : left) {
    lw = std::max(lw, s.size());
  }
  std::size_t mw = mhdr.size();
  for (const std::string& s : mid) {
    mw = std::max(mw, s.size());
  }
  const std::size_t rows = std::max({left.size(), mid.size(), right.size()});
  const auto ljust = [](const std::string& s, std::size_t w) {
    return s.size() >= w ? s : s + std::string(w - s.size(), ' ');
  };
  const auto cell =
      [&](const std::vector<std::string>& col, std::size_t i, std::size_t w) {
        return ljust(i < col.size() ? col[i] : std::string(), w);
      };
  lines.push_back("  " + ljust(lhdr, lw) + "   " + ljust(mhdr, mw) + "   " +
                  rhdr);
  lines.push_back("  " + std::string(lw, '-') + "   " + std::string(mw, '-') +
                  "   " + std::string(rhdr.size(), '-'));
  for (std::size_t i = 0; i < rows; ++i) {
    lines.push_back("  " + cell(left, i, lw) + "   " + cell(mid, i, mw) +
                    "   " + cell(right, i, 0));
  }
  return lines;
}

TEST_CASE(
    "format_rebinding_table is empty by default, three panels when "
    "relabelled") {
  const std::vector<std::array<int, 2>> moves{{1, 2}, {1, 3}, {2, 3}};
  CHECK(format_rebinding_table(moves, Labelling::OneTwoThree).empty());

  std::string joined;
  for (const std::string& line :
       format_rebinding_table(moves, Labelling::OneThreeTwo)) {
    joined += line + "\n";
  }
  CHECK(joined.find("Rebinding") != std::string::npos);
  CHECK(joined.find("Rebound (pegs)") != std::string::npos);
  CHECK(joined.find("label 2 -> peg 3") != std::string::npos);
  CHECK(joined.find("1: 1 -> 2") != std::string::npos);
}

// --- Compare two recipes (feature-spec §4.12) -------------------------------
// Two solves of the same tower from different pegs are one recipe with the
// pegs renamed. The renaming follows from the start and goal pegs alone: start
// to start, goal to goal, the third peg to the third peg.

// One step of a Comparison: each move is empty past its recipe's end.
struct ComparisonRow {
  std::size_t step;
  std::optional<std::array<int, 2>> first;
  std::optional<std::array<int, 2>> renamed;
  std::optional<std::array<int, 2>> second;
  bool matches;
};

// The roles of the three pegs in a recipe, in colour order: I (initial, the
// start peg), T (temporary, the third peg), G (goal).
inline const std::array<const char*, 3> ROLES{"I", "T", "G"};

// What the role letters stand for.
inline const char* const ROLE_LEGEND = "I = initial, T = temporary, G = goal";

// The heading over `rebinding_rows`: the renaming read in the variables.
inline const char* const REBINDING_HEADING =
    "Rebinding (in the first recipe's letters)";

// The pegs bound to the roles I, T and G by `recipe`: its start peg, its third
// peg and its goal peg.
inline std::array<int, 3> role_pegs(const Recipe& recipe) {
  return {recipe.start_peg,
          6 - recipe.start_peg - recipe.goal_peg,
          recipe.goal_peg};
}

TEST_CASE("role_pegs binds I, T and G to the start, third and goal pegs") {
  const Recipe recipe{"b", 2, {{2, 3}, {2, 1}, {3, 1}}, 2, 1};
  CHECK(role_pegs(recipe) == std::array<int, 3>{2, 3, 1});
}

// Two recipes of one disc count, side by side under a peg renaming:
// `renaming[p - 1]` is the peg that peg `p` of `first` becomes (1-indexed),
// and there is one row per step of the longer recipe.
struct Comparison {
  Recipe first;
  Recipe second;
  std::array<int, 3> renaming;
  std::vector<ComparisonRow> rows;

  // The colour label (1, 2 or 3) of `peg`: its role's colour. A peg's role in
  // its recipe is I (initial, the start peg), T (temporary, the third peg) or G
  // (goal), coloured 1, 2 and 3 in every comparison; `renamed` says the peg is
  // named in the second recipe. The renaming maps each role of the first
  // recipe to the same role of the second, so a peg and its image share a
  // colour.
  int colour_of(int peg, bool renamed) const {
    const std::array<int, 3> roles = role_pegs(renamed ? second : first);
    const auto found = std::find(roles.begin(), roles.end(), peg);
    return found == roles.end() ? 1
                                : static_cast<int>(found - roles.begin()) + 1;
  }

  // The number of rows whose moves do not match.
  std::size_t differing() const {
    return static_cast<std::size_t>(
        std::count_if(rows.begin(), rows.end(), [](const ComparisonRow& row) {
          return !row.matches;
        }));
  }
};

// The renaming that turns the first recipe's start and goal pegs into the
// second's: `renaming[p - 1]` for each peg `p` = 1, 2, 3.
inline std::array<int, 3> peg_renaming(int first_start,
                                       int first_goal,
                                       int second_start,
                                       int second_goal) {
  std::array<int, 3> renaming{};
  renaming[static_cast<std::size_t>(first_start - 1)] = second_start;
  renaming[static_cast<std::size_t>(first_goal - 1)] = second_goal;
  renaming[static_cast<std::size_t>(6 - first_start - first_goal - 1)] =
      6 - second_start - second_goal;
  return renaming;
}

TEST_CASE("peg_renaming maps start to start, goal to goal, third to third") {
  CHECK(peg_renaming(1, 3, 2, 1) == std::array<int, 3>{2, 3, 1});
  CHECK(peg_renaming(1, 3, 1, 3) == std::array<int, 3>{1, 2, 3});
}

// Refusal of compare() for two recipes of different disc counts.
inline const char* const COMPARE_SAME_DISC_COUNT =
    "Only recipes of the same disc count can be compared.";

// Set two recipes of the same disc count side by side; empty when the disc
// counts differ (show COMPARE_SAME_DISC_COUNT then).
inline std::optional<Comparison> compare(const Recipe& first,
                                         const Recipe& second) {
  if (first.disk_count != second.disk_count) {
    return std::nullopt;
  }
  const std::array<int, 3> renaming = peg_renaming(first.start_peg,
                                                   first.goal_peg,
                                                   second.start_peg,
                                                   second.goal_peg);
  const auto rename = [&](int peg) {
    return renaming[static_cast<std::size_t>(peg - 1)];
  };
  const std::size_t steps =
      std::max(first.default_moves.size(), second.default_moves.size());
  std::vector<ComparisonRow> rows;
  for (std::size_t i = 0; i < steps; ++i) {
    ComparisonRow row{i + 1, std::nullopt, std::nullopt, std::nullopt, false};
    if (i < first.default_moves.size()) {
      const std::array<int, 2> mv = first.default_moves[i];
      row.first = mv;
      row.renamed = std::array<int, 2>{rename(mv[0]), rename(mv[1])};
    }
    if (i < second.default_moves.size()) {
      row.second = second.default_moves[i];
    }
    row.matches = row.renamed.has_value() && row.renamed == row.second;
    rows.push_back(row);
  }
  return Comparison{first, second, renaming, rows};
}

// One piece of a comparison line: its text and the colour label (1, 2 or 3)
// it is drawn in, or 0 for the default colour.
struct Segment {
  std::string text;
  int colour_label;
};

// The line naming both recipes, their pegs and the disc count.
inline std::string comparison_heading(const Comparison& comparison) {
  const Recipe& first = comparison.first;
  const Recipe& second = comparison.second;
  return "Comparing '" + first.name + "' (peg " +
         std::to_string(first.start_peg) + " to peg " +
         std::to_string(first.goal_peg) + ") with '" + second.name + "' (peg " +
         std::to_string(second.start_peg) + " to peg " +
         std::to_string(second.goal_peg) + "), " +
         std::to_string(first.disk_count) + " discs:";
}

// The renaming as a table: one row per peg `p` of the first recipe, `peg p`
// beside the peg it becomes in the second, both in the colour of `p`'s role.
inline std::vector<std::array<Segment, 2>> renaming_rows(
    const Comparison& comparison) {
  std::vector<std::array<Segment, 2>> rows;
  for (int peg = 1; peg <= 3; ++peg) {
    const int image = comparison.renaming[static_cast<std::size_t>(peg - 1)];
    const int colour = comparison.colour_of(peg, false);
    rows.push_back({Segment{"peg " + std::to_string(peg), colour},
                    Segment{"peg " + std::to_string(image), colour}});
  }
  return rows;
}

// The roles as variables: one row per role, `I = <peg>` for the first recipe
// beside the same for the second, both in the role's colour, so a reader sees
// the colours as the variables I, T and G, bound to different pegs by each
// recipe.
inline std::vector<std::array<Segment, 2>> binding_rows(
    const Comparison& comparison) {
  const std::array<int, 3> firsts = role_pegs(comparison.first);
  const std::array<int, 3> seconds = role_pegs(comparison.second);
  std::vector<std::array<Segment, 2>> rows;
  for (std::size_t k = 0; k < ROLES.size(); ++k) {
    const std::string role = ROLES[k];
    const int colour = static_cast<int>(k) + 1;
    rows.push_back(
        {Segment{role + " = " + std::to_string(firsts[k]), colour},
         Segment{role + " = " + std::to_string(seconds[k]), colour}});
  }
  return rows;
}

TEST_CASE("binding_rows gives each recipe's peg for I, T and G") {
  const Recipe first{"a", 2, {{1, 2}, {1, 3}, {2, 3}}, 1, 3};
  const Recipe second{"b", 2, {{2, 3}, {2, 1}, {3, 1}}, 2, 1};
  const std::optional<Comparison> comparison = compare(first, second);
  REQUIRE(comparison.has_value());
  const std::vector<std::array<Segment, 2>> rows = binding_rows(*comparison);
  REQUIRE(rows.size() == 3);
  CHECK(rows[1][0].text == "T = 2");
  CHECK(rows[1][1].text == "T = 3");
  CHECK(rows[1][1].colour_label == 2);
}

// The renaming read in the first recipe's variables, one row per role: the
// role (I, T or G) of one of the first recipe's pegs, and the role in the first
// recipe of the peg it becomes. `I -> I, T -> G, G -> T` says the second recipe
// is the first with its T and G pegs swapped. Each letter is drawn in its own
// role's colour.
inline std::vector<std::array<Segment, 2>> rebinding_rows(
    const Comparison& comparison) {
  const std::array<int, 3> firsts = role_pegs(comparison.first);
  std::vector<std::array<Segment, 2>> rows;
  for (std::size_t k = 0; k < ROLES.size(); ++k) {
    const int image =
        comparison.renaming[static_cast<std::size_t>(firsts[k] - 1)];
    const std::size_t j = static_cast<std::size_t>(
        std::find(firsts.begin(), firsts.end(), image) - firsts.begin());
    rows.push_back({Segment{ROLES[k], static_cast<int>(k) + 1},
                    Segment{ROLES[j], static_cast<int>(j) + 1}});
  }
  return rows;
}

TEST_CASE("rebinding_rows reads the renaming in the first recipe's letters") {
  const Recipe first{"a", 2, {{1, 3}, {1, 2}, {3, 2}}, 1, 3};
  const Recipe second{"b", 2, {{1, 2}, {1, 3}, {2, 3}}, 1, 2};
  const std::optional<Comparison> comparison = compare(first, second);
  REQUIRE(comparison.has_value());
  const std::vector<std::array<Segment, 2>> rows = rebinding_rows(*comparison);
  REQUIRE(rows.size() == 3);
  CHECK(rows[0][1].text == "I");
  CHECK(rows[1][1].text == "G");
  CHECK(rows[1][1].colour_label == 3);
  CHECK(rows[2][1].text == "T");
}

// One recipe's moves as coloured list rows, one per step of the comparison:
// `<step>: <from> -> <to>` with each peg number its own segment, coloured by
// Comparison::colour_of (the second recipe's pegs in the colour of the
// first-recipe peg that renames to them), ending in a plain `  *` when the
// step's moves differ under the renaming, and empty past the end of a shorter
// recipe, so the two lists line up step for step. `second` picks the second
// recipe's moves.
inline std::vector<std::vector<Segment>> comparison_list_segments(
    const Comparison& comparison,
    bool second) {
  std::vector<std::vector<Segment>> rows;
  for (const ComparisonRow& row : comparison.rows) {
    const std::optional<std::array<int, 2>>& mv =
        second ? row.second : row.first;
    std::vector<Segment> cell;
    if (mv) {
      cell = {
          {std::to_string(row.step) + ": ", 0},
          {std::to_string((*mv)[0]), comparison.colour_of((*mv)[0], second)},
          {" -> ", 0},
          {std::to_string((*mv)[1]), comparison.colour_of((*mv)[1], second)}};
    }
    if (!row.matches) {
      cell.push_back({"  *", 0});
    }
    rows.push_back(cell);
  }
  return rows;
}

// One recipe's moves as plain list rows: comparison_list_segments, each row's
// texts joined.
inline std::vector<std::string> comparison_list(const Comparison& comparison,
                                                bool second) {
  std::vector<std::string> cells;
  for (const std::vector<Segment>& row :
       comparison_list_segments(comparison, second)) {
    std::string cell;
    for (const Segment& segment : row) {
      cell += segment.text;
    }
    cells.push_back(cell);
  }
  return cells;
}

// `row` without the `  *` segment that marks a differing step.
inline std::vector<Segment> without_mark(const std::vector<Segment>& row) {
  std::vector<Segment> kept;
  for (const Segment& segment : row) {
    if (segment.text != "  *") {
      kept.push_back(segment);
    }
  }
  return kept;
}

// One step (1-indexed) of the first recipe renamed, beside the second's move:
// the line a GUI shows under the two lists for the selected step, each peg
// number its own segment coloured by Comparison::colour_of.
inline std::vector<Segment> renamed_step_segments(const Comparison& comparison,
                                                  std::size_t step) {
  const ComparisonRow& row = comparison.rows[step - 1];
  const std::string& first = comparison.first.name;
  const std::string& second = comparison.second.name;
  const std::string label = "Step " + std::to_string(step) + ": '" + first;
  std::vector<Segment> line;
  const auto add_move = [&](const std::array<int, 2>& mv, bool renamed) {
    line.push_back(
        {std::to_string(mv[0]), comparison.colour_of(mv[0], renamed)});
    line.push_back({" -> ", 0});
    line.push_back(
        {std::to_string(mv[1]), comparison.colour_of(mv[1], renamed)});
  };
  if (row.first && row.renamed) {
    line.push_back({label + "' ", 0});
    add_move(*row.first, false);
    line.push_back({", renamed ", 0});
    add_move(*row.renamed, true);
  } else {
    line.push_back({label + "' has no move", 0});
  }
  if (row.second) {
    line.push_back({"; '" + second + "' ", 0});
    add_move(*row.second, true);
  } else {
    line.push_back({"; '" + second + "' has no move", 0});
  }
  line.push_back({row.matches ? "." : " (differs).", 0});
  return line;
}

// The line counting the steps that differ.
inline std::string comparison_summary(const Comparison& comparison) {
  const std::size_t differing = comparison.differing();
  if (differing == 0) {
    return "Every move matches under the renaming.";
  }
  return std::to_string(differing) + " of " +
         std::to_string(comparison.rows.size()) + " steps " +
         (differing == 1 ? "differs" : "differ") + " (marked *).";
}

// The text of `cell` without the `  *` that marks a differing step.
inline std::string without_mark(const std::string& cell) {
  const std::string mark = "  *";
  return cell.size() >= mark.size() &&
                 cell.compare(cell.size() - mark.size(), mark.size(), mark) == 0
             ? cell.substr(0, cell.size() - mark.size())
             : cell;
}

// The comparison as plain text lines, for a front-end without lists: the
// heading, the renaming table, the roles as variables (each recipe's peg for I,
// T and G), the two recipes' moves in two columns, and the summary. Trailing
// spaces are trimmed.
inline std::vector<std::string> format_comparison(
    const Comparison& comparison) {
  const std::array<std::string, 2> names{comparison.first.name,
                                         comparison.second.name};
  std::vector<std::string> lines{comparison_heading(comparison), "  Renaming:"};
  const auto columns = [&](const std::vector<std::string>& left,
                           const std::vector<std::string>& right,
                           const std::string& indent) {
    std::array<std::size_t, 2> widths{names[0].size(), names[1].size()};
    for (std::size_t i = 0; i < left.size(); ++i) {
      widths[0] = std::max(widths[0], without_mark(left[i]).size());
      widths[1] = std::max(widths[1], without_mark(right[i]).size());
    }
    const auto row = [&](const std::string& a, const std::string& b) {
      std::string text =
          indent + a + std::string(widths[0] - a.size(), ' ') + "   " + b;
      text.erase(text.find_last_not_of(' ') + 1);
      lines.push_back(text);
    };
    row(names[0], names[1]);
    row(std::string(widths[0], '-'), std::string(widths[1], '-'));
    for (std::size_t i = 0; i < left.size(); ++i) {
      row(left[i], right[i]);
    }
  };
  std::vector<std::string> renaming_left;
  std::vector<std::string> renaming_right;
  for (const std::array<Segment, 2>& pair : renaming_rows(comparison)) {
    renaming_left.push_back(pair[0].text);
    renaming_right.push_back(pair[1].text);
  }
  columns(renaming_left, renaming_right, "    ");
  lines.push_back(std::string("  Variables (") + ROLE_LEGEND + "):");
  std::vector<std::string> bindings_left;
  std::vector<std::string> bindings_right;
  for (const std::array<Segment, 2>& pair : binding_rows(comparison)) {
    bindings_left.push_back(pair[0].text);
    bindings_right.push_back(pair[1].text);
  }
  columns(bindings_left, bindings_right, "    ");
  lines.push_back(std::string("  ") + REBINDING_HEADING + ":");
  for (const std::array<Segment, 2>& pair : rebinding_rows(comparison)) {
    lines.push_back("    " + pair[0].text + " -> " + pair[1].text);
  }
  std::vector<std::string> first_moves;
  for (const std::string& cell : comparison_list(comparison, false)) {
    first_moves.push_back(without_mark(cell));
  }
  columns(first_moves, comparison_list(comparison, true), "  ");
  lines.push_back("  " + comparison_summary(comparison));
  return lines;
}

TEST_CASE(
    "format_comparison sets two recipes side by side under the "
    "renaming") {
  const Recipe first{"a", 2, {{1, 2}, {1, 3}, {2, 3}}, 1, 3};
  const Recipe second{"b", 2, {{2, 3}, {2, 1}, {3, 2}}, 2, 1};
  const std::optional<Comparison> comparison = compare(first, second);
  REQUIRE(comparison.has_value());
  CHECK(comparison->colour_of(3, true) == 2);
  const std::vector<std::string> expected{
      "Comparing 'a' (peg 1 to peg 3) with 'b' (peg 2 to peg 1), 2 discs:",
      "  Renaming:",
      "    a       b",
      "    -----   -----",
      "    peg 1   peg 2",
      "    peg 2   peg 3",
      "    peg 3   peg 1",
      "  Variables (I = initial, T = temporary, G = goal):",
      "    a       b",
      "    -----   -----",
      "    I = 1   I = 2",
      "    T = 2   T = 3",
      "    G = 3   G = 1",
      "  Rebinding (in the first recipe's letters):",
      "    I -> T",
      "    T -> G",
      "    G -> I",
      "  a           b",
      "  ---------   ---------",
      "  1: 1 -> 2   1: 2 -> 3",
      "  2: 1 -> 3   2: 2 -> 1",
      "  3: 2 -> 3   3: 3 -> 2  *",
      "  1 of 3 steps differs (marked *).",
  };
  CHECK(format_comparison(*comparison) == expected);
  std::string step;
  for (const Segment& segment : renamed_step_segments(*comparison, 3)) {
    step += segment.text;
  }
  CHECK(step == "Step 3: 'a' 2 -> 3, renamed 3 -> 1; 'b' 3 -> 2 (differs).");
  CHECK(renamed_step_segments(*comparison, 3)[1].colour_label == 2);
  const std::vector<Segment> row =
      comparison_list_segments(*comparison, true)[2];
  REQUIRE(row.size() == 5);
  CHECK(row[1].text == "3");
  CHECK(row[1].colour_label == 2);
  CHECK(row[3].colour_label == 1);
  CHECK(row[4].text == "  *");
}

TEST_CASE("compare refuses recipes of different disc counts") {
  const Recipe one{"one", 1, {{1, 3}}, 1, 3};
  const Recipe two{"two", 2, {{1, 2}, {1, 3}, {2, 3}}, 1, 3};
  CHECK_FALSE(compare(one, two).has_value());
}

}  // namespace hanoi
