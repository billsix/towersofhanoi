// Copyright (c) 2026 William Emerison Six -- GNU GPL v2 or later.
//
// The widget-ID check of the Dear ImGui window. Dear ImGui names each widget by
// an ID hashed from its label and the scope it is drawn in; of two widgets
// drawn with one ID, only the first takes clicks. This file is compiled only
// into the `hanoi-widget-ids` program (CMakeLists.txt), which is main.cpp built
// with Dear ImGui's test-engine hooks turned on: Dear ImGui then reports every
// widget it draws to the functions below. The program plays a script that
// brings the game to a won state with two saved recipes, opens each menu and
// dialog in turn with clicks of a mouse that is not there, and exits with
// status 1 when any frame drew two widgets with one ID, or when a step did not
// draw a widget it names. Run it with tools/check_widget_ids.sh; with
// HANOI_WIDGET_IDS_LIST set it also prints each widget the first time it is
// drawn.
//
// main.cpp includes this file after its unnamed namespace, so the script can
// read and change the App and call the program's own functions.
#pragma once

#include "imgui.h"
#include "imgui_internal.h"

#include <cstddef>
#include <cstdio>
#include <cstdlib>
#include <functional>
#include <map>
#include <set>
#include <string>
#include <vector>

// Unnamed, as main.cpp's App is: a type that holds one cannot be seen from
// another file.
namespace {
namespace widget_id_check {

// One widget, as Dear ImGui reported it while drawing a frame.
struct Item {
  ImGuiID id = 0;
  ImRect box;
  std::string window;  // the window it was drawn in
  // Empty for a widget that reports none: a combo box, a scrollbar, and any
  // widget below the window's bottom edge (its ID is still checked).
  std::string label;
};

// What a click of the script lands on: the first widget of the last frame
// with this label. A widget that reports no label is named by the window it
// is in and the label it is drawn with, from which its ID is computed.
struct Target {
  std::string label;
  bool label_is_prefix = false;
  std::string window;
};

// One step of the script.
struct Step {
  std::string name;
  // Changes the program's state before the step's first frame; may be empty.
  std::function<void(App&)> prepare;
  // Clicked one after another, each on a menu or a combo box, to open it.
  std::vector<Target> clicks;
  // Labels the step must draw; one that never appears fails the check, so a
  // menu or dialog that did not open is not passed over.
  std::vector<std::string> expected;
};

// Frames between two actions: Dear ImGui handles a mouse move and a button
// press in separate frames, and a window opened in one frame draws its
// widgets in the next.
constexpr int kFramesPerAction = 4;

struct State {
  std::vector<Item> items;  // the frame being drawn, or just drawn
  std::size_t step = 0;
  int action = -1;  // -1: prepare; then the index of the step's next click
  int frames_until_action = 0;
  bool button_is_down = false;
  ImVec2 mouse{-1.0f, -1.0f};  // where the script's last click was
  int frames = 0;
  std::set<ImGuiID> ids_seen;
  std::set<std::string> labels_seen_in_step;
  // One line per shared ID, keyed by the ID so a clash drawn in every frame
  // is reported once.
  std::map<ImGuiID, std::string> clashes;
  std::vector<std::string> missing;
};

State state;

std::string describe(const Item& item) {
  return "\"" + (item.label.empty() ? "(no label)" : item.label) + "\" in \"" +
         item.window + "\"";
}

// Record every ID that two widgets of the frame just drawn share.
void record_clashes(const std::string& step_name) {
  std::map<ImGuiID, const Item*> first_with_id;
  const bool list_widgets = std::getenv("HANOI_WIDGET_IDS_LIST") != nullptr;
  for (const Item& item : state.items) {
    if (state.ids_seen.insert(item.id).second && list_widgets) {
      std::printf("0x%08X %s (step \"%s\")\n",
                  item.id,
                  describe(item).c_str(),
                  step_name.c_str());
    }
    if (!item.label.empty()) {
      state.labels_seen_in_step.insert(item.label);
    }
    const auto [found, inserted] = first_with_id.emplace(item.id, &item);
    if (inserted) {
      continue;
    }
    char id_text[16];
    std::snprintf(id_text, sizeof id_text, "0x%08X", item.id);
    const std::string line = std::string{id_text} + " (step \"" + step_name +
                             "\"): " + describe(*found->second) + " and " +
                             describe(item);
    // A window's first frame reports no labels, so a later frame's line,
    // which has them, replaces it.
    const auto [clash, added] = state.clashes.emplace(item.id, line);
    if (!added && !item.label.empty()) {
      clash->second = line;
    }
  }
}

// The widget of the last frame that a target names, or nullptr.
const Item* find(const Target& target) {
  // A widget drawn straight into a window has the hash of its label, seeded
  // with the hash of the window's name.
  const ImGuiID id_in_window =
      ImHashStr(target.label.c_str(), 0, ImHashStr(target.window.c_str()));
  for (const Item& item : state.items) {
    if (!target.window.empty()) {
      if (item.id == id_in_window) {
        return &item;
      }
    } else if (target.label_is_prefix ? item.label.rfind(target.label, 0) == 0
                                      : item.label == target.label) {
      return &item;
    }
  }
  return nullptr;
}

// Win a three-disc game by hand and save it twice, so that every menu is
// enabled and the Recipe menu and the Compare window have recipes to list.
void win_and_save_two_recipes(App& app) {
  app.help_shown = true;  // the first-run help would cover the window
  const int solution[7][2] =
      {{0, 2}, {0, 1}, {2, 1}, {0, 2}, {1, 0}, {1, 2}, {0, 2}};
  for (const auto& move : solution) {
    do_board_move(app, move[0], move[1]);
  }
  app.registry.save(app.recorder.to_recipe("first", app.game));
  app.registry.save(app.recorder.to_recipe("second", app.game));
  app.won_once = true;
  app.open_win = false;  // its own step opens it
}

std::vector<Step> script() {
  return {
      {"board", win_and_save_two_recipes, {}, {"##board"}},
      {"Game menu", {}, {{"Game"}}, {"New Game (Same Size)", "Quit"}},
      {"New Game menu",
       {},
       {{"Game"}, {"New Game"}, {"Start peg"}, {"Goal peg"}},
       {"1 disks", "10 disks", "Start peg", "Goal peg"}},
      {"Relabel menu", {}, {{"Relabel"}}, {"1 2 3", "3 2 1"}},
      {"Recipe menu",
       {},
       {{"Recipe"}, {"first  (", true}},
       {"Save current solution", "Compare recipes...", "View", "Apply"}},
      {"Help menu", {}, {{"Help"}}, {"How to Play"}},
      {"How to Play dialog",
       [](App& app) { app.open_help = true; },
       {},
       {"Got it"}},
      {"Save recipe dialog",
       [](App& app) { app.open_save = true; },
       {},
       {"##name", "Save", "Cancel"}},
      {"You solved it! dialog",
       [](App& app) { app.open_win = true; },
       {},
       {"Got it"}},
      {"Save solution? dialog",
       [](App& app) {
         app.pending_new_game = 3;
         app.open_discard_save = true;
       },
       {},
       {"Save", "Don't save"}},
      {"Illegal move dialog",
       [](App& app) {
         app.illegal_msg = "The game is already solved - start a new game.";
         app.open_illegal = true;
       },
       {},
       {"OK"}},
      // The two combo boxes report no label. Choosing "first" closes the
      // first one's list.
      {"Compare recipes window",
       [](App& app) { app.open_compare = true; },
       {{"##compare-first", false, "Compare recipes"},
        {"first"},
        {"##compare-second", false, "Compare recipes"}},
       {"first", "second", "##step0", "Close"}},
      {"recipe view and history review",
       [](App& app) {
         app.labelling = hanoi::Labelling::TwoThreeOne;
         view_recipe(app, "first");
         app.review_move(2);
       },
       {},
       {"1: 1 -> 3##move0", "Back to current"}},
      {"Continue from here? dialog",
       [](App& app) {
         app.pending_fp = 0;
         app.pending_tp = 1;
         app.open_continue = true;
       },
       {},
       {"Yes", "No"}},
  };
}

// Print the result and end the program: status 0 only when no ID was shared
// and every step drew what it names.
[[noreturn]] void report_and_exit() {
  for (const auto& [id, line] : state.clashes) {
    std::printf("shared ID %s\n", line.c_str());
  }
  for (const std::string& line : state.missing) {
    std::printf("not drawn: %s\n", line.c_str());
  }
  const bool passed = state.clashes.empty() && state.missing.empty();
  std::printf("%d frame(s), %zu widget(s) seen, %zu shared ID(s): %s\n",
              state.frames,
              state.ids_seen.size(),
              state.clashes.size(),
              passed ? "WIDGET IDS OK" : "WIDGET IDS FAILED");
  std::fflush(stdout);
  std::exit(passed ? 0 : 1);
}

}  // namespace widget_id_check
}  // namespace

// The four functions Dear ImGui calls when IMGUI_ENABLE_TEST_ENGINE is defined
// (declared in imgui_internal.h).

void ImGuiTestEngineHook_ItemAdd(ImGuiContext* ctx,
                                 ImGuiID id,
                                 const ImRect& bb,
                                 const ImGuiLastItemData* item_data) {
  // A window reports itself with no item data, and its title bar with the
  // window's move ID; neither is a widget.
  if (item_data == nullptr || id == ctx->CurrentWindow->MoveId) {
    return;
  }
  widget_id_check::state.items.push_back(
      {id, bb, ctx->CurrentWindow->Name, ""});
}

void ImGuiTestEngineHook_ItemInfo(ImGuiContext* /*ctx*/,
                                  ImGuiID id,
                                  const char* label,
                                  ImGuiItemStatusFlags /*flags*/) {
  std::vector<widget_id_check::Item>& items = widget_id_check::state.items;
  if (!items.empty() && items.back().id == id) {
    items.back().label = label;
  }
}

void ImGuiTestEngineHook_Log(ImGuiContext* /*ctx*/, const char* /*fmt*/, ...) {}

const char* ImGuiTestEngine_FindItemDebugLabel(ImGuiContext* /*ctx*/,
                                               ImGuiID /*id*/) {
  return nullptr;
}

namespace {

// Called by main_loop before each frame is drawn: checks the frame just
// drawn, then takes the script's next action, and ends the program after the
// last one.
void widget_id_check_step(App& app) {
  using widget_id_check::state;
  static const std::vector<widget_id_check::Step> steps =
      widget_id_check::script();
  ImGuiContext& context = *ImGui::GetCurrentContext();
  ImGuiIO& io = ImGui::GetIO();
  context.TestEngineHookItems = true;

  const widget_id_check::Step& step = steps[state.step];
  widget_id_check::record_clashes(step.name);
  ++state.frames;

  // Every frame, after the position the SDL backend has just reported for
  // the real pointer, so that a button is released where it was pressed.
  io.AddMousePosEvent(state.mouse.x, state.mouse.y);
  if (state.button_is_down) {
    io.AddMouseButtonEvent(0, false);
    state.button_is_down = false;
  }
  if (state.frames_until_action > 0) {
    --state.frames_until_action;
    state.items.clear();
    return;
  }
  state.frames_until_action = widget_id_check::kFramesPerAction;

  if (state.action < 0) {
    // A step starts with every menu and dialog of the one before it closed.
    if (context.OpenPopupStack.Size > 0) {
      ImGui::ClosePopupToLevel(0, false);
    }
    state.labels_seen_in_step.clear();
    if (step.prepare) {
      step.prepare(app);
    }
    state.action = 0;
  } else if (static_cast<std::size_t>(state.action) < step.clicks.size()) {
    const widget_id_check::Target& target =
        step.clicks[static_cast<std::size_t>(state.action)];
    const widget_id_check::Item* item = widget_id_check::find(target);
    if (item == nullptr) {
      state.missing.push_back("step \"" + step.name + "\": nothing to click " +
                              "for \"" + target.label + "\"");
    } else {
      state.mouse = item->box.GetCenter();
      io.AddMousePosEvent(state.mouse.x, state.mouse.y);
      io.AddMouseButtonEvent(0, true);
      state.button_is_down = true;
    }
    ++state.action;
  } else {
    for (const std::string& label : step.expected) {
      if (state.labels_seen_in_step.count(label) == 0) {
        state.missing.push_back("step \"" + step.name + "\": \"" + label +
                                "\"");
      }
    }
    state.action = -1;
    state.frames_until_action = 0;
    ++state.step;
    if (state.step == steps.size()) {
      widget_id_check::report_and_exit();
    }
  }
  state.items.clear();
}

}  // namespace
