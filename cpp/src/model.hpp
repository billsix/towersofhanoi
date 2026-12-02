// Copyright (c) 2026 William Emerison Six
//
// This program is free software; you can redistribute it and/or modify it under
// the terms of the GNU General Public License as published by the Free Software
// Foundation; either version 2 of the License, or (at your option) any later
// version.
//
// Core Towers of Hanoi game state and legal-move enumeration -- the C++ port of
// the canonical Python `hanoimodel.py` (the behaviour oracle). The three pegs
// are stacks of disk sizes; pegs are 0-indexed here (the 1-indexed labels the
// player sees are a presenter concern). Kept in sync with the Python
// feature-for-feature; do not diverge.
#pragma once

#include <array>
#include <optional>
#include <vector>

// Tests live BESIDE the code (doctest), each TEST_CASE right after the thing it
// tests. The GUI/wasm binaries compile them out with -DDOCTEST_CONFIG_DISABLE
// (set in CMakeLists.txt), which turns every TEST_CASE into an uninstantiated
// no-op; only the `make test` executable builds and runs them. Mirrors
// python/tests/test_hanoimodel.py (the behaviour oracle).
#include <doctest/doctest.h>

namespace hanoi {

// A single disk move between two physical (0-indexed) pegs.
struct Move {
  int from_peg;
  int to_peg;
};

// A Towers of Hanoi game: three pegs holding stacks of disk sizes (larger
// number = larger disk; the top of a peg is the vector's last element).
class Game {
public:
  // Start with all disks on peg 0, largest at the bottom, smallest on top; the
  // game is won on peg 2.
  explicit Game(int num_disks) : Game{num_disks, 0, 2} {}

  // A game whose disks start on `start_peg` and are won on `goal_peg` (both
  // 0-indexed), or nullopt unless both are 0, 1 or 2 and they differ. The pegs
  // keep their places: a tower starting on peg 1 stands in the centre
  // (feature-spec §4.1).
  [[nodiscard]] static std::optional<Game>
  with_pegs(int num_disks, int start_peg, int goal_peg) {
    const bool in_range =
        start_peg >= 0 && start_peg <= 2 && goal_peg >= 0 && goal_peg <= 2;
    if (!in_range || start_peg == goal_peg) {
      return std::nullopt;
    }
    return Game{num_disks, start_peg, goal_peg};
  }

  // Whether every disk has been moved onto the goal peg (a win).
  [[nodiscard]] bool check_win_condition() const {
    return static_cast<int>(towers_[goal_peg_].size()) == num_disks_;
  }

  // The currently legal moves, in the canonical peg-pair order.
  [[nodiscard]] std::vector<Move> move_options() const {
    std::vector<Move> options;
    static constexpr std::array<Move, 6> kPegPairs{
        {{0, 1}, {0, 2}, {1, 0}, {1, 2}, {2, 0}, {2, 1}}};
    for (const Move &m : kPegPairs) {
      if (is_valid_move(m.from_peg, m.to_peg)) {
        options.push_back(m);
      }
    }
    return options;
  }

  // Pop the source peg's top disk onto the destination peg and count the move.
  // Precondition: `m` is one of `move_options()`.
  void apply(const Move &m) {
    const int disk = towers_[m.from_peg].back();
    towers_[m.from_peg].pop_back();
    towers_[m.to_peg].push_back(disk);
    ++current_moves_;
  }

  [[nodiscard]] const std::array<std::vector<int>, 3> &towers() const {
    return towers_;
  }
  [[nodiscard]] int num_disks() const { return num_disks_; }
  [[nodiscard]] int current_moves() const { return current_moves_; }
  // The 0-indexed peg the disks started on, and the one they must all reach.
  [[nodiscard]] int start_peg() const { return start_peg_; }
  [[nodiscard]] int goal_peg() const { return goal_peg_; }
  // Whether this game's solution may be saved as a recipe: only a game from
  // peg 1 to peg 3 (feature-spec §4.1).
  [[nodiscard]] bool can_save_recipe() const {
    return start_peg_ == 0 && goal_peg_ == 2;
  }

private:
  // Precondition: the pegs are a valid pair (checked by with_pegs).
  Game(int num_disks, int start_peg, int goal_peg)
      : num_disks_{num_disks}, start_peg_{start_peg}, goal_peg_{goal_peg} {
    for (int size = num_disks; size > 0; --size) {
      towers_[start_peg].push_back(size);
    }
  }

  // Whether the top of `from_peg` may legally move to `to_peg`.
  [[nodiscard]] bool is_valid_move(int from_peg, int to_peg) const {
    if (towers_[from_peg].empty()) { // source empty
      return false;
    }
    if (!towers_[to_peg].empty() &&
        towers_[from_peg].back() >
            towers_[to_peg].back()) { // larger on smaller
      return false;
    }
    return true;
  }

  std::array<std::vector<int>, 3> towers_{};
  int num_disks_ = 0;
  int current_moves_ = 0;
  int start_peg_ = 0;
  int goal_peg_ = 2;
};

// Game's tests sit right after the class (a TEST_CASE can't live inside a class
// body). They are inside namespace hanoi, so the types are unqualified.
TEST_CASE("a fresh game stacks every disk on peg 0, largest at the bottom") {
  const Game game{3};
  CHECK(game.towers()[0] == std::vector<int>{3, 2, 1});
  CHECK(game.towers()[1].empty());
  CHECK(game.towers()[2].empty());
  CHECK(game.num_disks() == 3);
  CHECK(game.current_moves() == 0);
  CHECK_FALSE(game.check_win_condition()); // nothing on peg 2 yet
}

TEST_CASE("check_win_condition is true once every disk reaches peg 2") {
  Game game{1};
  CHECK_FALSE(game.check_win_condition());
  game.apply(Move{0, 2}); // the only disk to the goal peg
  CHECK(game.check_win_condition());
}

TEST_CASE("with_pegs stacks on the start peg and wins on the goal peg") {
  const std::optional<Game> centre = Game::with_pegs(2, 1, 0);
  REQUIRE(centre.has_value());
  CHECK(centre->towers()[1] == std::vector<int>{2, 1});
  CHECK(centre->towers()[0].empty());
  CHECK_FALSE(centre->can_save_recipe());
  CHECK(Game{2}.can_save_recipe());
  CHECK_FALSE(Game::with_pegs(2, 1, 1).has_value()); // start == goal
  CHECK_FALSE(Game::with_pegs(2, 3, 1).has_value()); // no peg 3 (0-indexed)
  Game one = *Game::with_pegs(1, 1, 0);
  one.apply(Move{1, 2});
  CHECK_FALSE(one.check_win_condition()); // peg 2 is not this game's goal
}

TEST_CASE("move_options yields the legal moves in canonical peg-pair order") {
  const Game game{3};
  const std::vector<Move> options = game.move_options();
  REQUIRE(options.size() == 2); // off peg 0 only: to peg 1 or peg 2
  CHECK(options[0].from_peg == 0);
  CHECK(options[0].to_peg == 1);
  CHECK(options[1].from_peg == 0);
  CHECK(options[1].to_peg == 2);
}

TEST_CASE("applying moves walks the state and the legal-move set in step") {
  Game game{3};

  game.apply(game.move_options()[0]); // (0,1): smallest disk to peg 1
  CHECK(game.towers()[0] == std::vector<int>{3, 2});
  CHECK(game.towers()[1] == std::vector<int>{1});
  CHECK(game.move_options().size() == 3); // (0,2),(1,0),(1,2)

  game.apply(game.move_options()[2]); // (1,2): disk 1 to peg 2
  CHECK(game.towers()[2] == std::vector<int>{1});
  CHECK(game.move_options().size() == 3); // (0,1),(2,0),(2,1)

  game.apply(game.move_options()[0]); // (0,1): disk 2 to peg 1
  CHECK(game.towers()[0] == std::vector<int>{3});
  CHECK(game.towers()[1] == std::vector<int>{2});

  game.apply(game.move_options()[2]); // (2,1): disk 1 onto disk 2
  CHECK(game.towers()[1] == std::vector<int>{2, 1});
  CHECK(game.current_moves() == 4);
}

} // namespace hanoi
