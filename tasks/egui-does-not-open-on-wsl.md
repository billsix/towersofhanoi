# The Rust egui program does not open on WSL

**Status:** open; fix A is in the three Makefiles since 2026-12-23; only the
maintainer's check on WSL is left

**Priority:** 4

**Difficulty:** 2

## BLUF

On WSL, `make egui` in `rust/` complains about Wayland and shows no window, while the
other graphical programs work. The likely cause is a missing mount: WSL's Wayland socket
is a link into `/mnt/wslg`, which the Makefile does not pass to the container. The other
programs fall back to X11; egui does not. The fix, made 2026-12-23: mount the Wayland
socket itself, following that link, and pass `WAYLAND_DISPLAY` only when the socket is
there. Done means `make egui` opens a window on WSL and still does on a Linux desktop.

## Context

- `rust/Makefile`, `WAYLAND_FLAGS_FOR_CONTAINER`: when the problem was found, it passed
  `WAYLAND_DISPLAY` and mounted the whole runtime directory. That is enough on a Linux
  desktop, where the socket is a real file in that directory, but not on WSL. Since
  2026-12-23 it mounts the socket itself, and only when there is one.
- `rust/hanoi-egui/` uses eframe 0.29.1, which opens its window with winit 0.30.13.

## What was found (2026-12-23)

1. **On WSL the socket is somewhere else.** It is `/mnt/wslg/runtime-dir/wayland-0`, and
   `/run/user/1000/wayland-0` is a link to it, made by WSL or by hand
   (https://github.com/microsoft/WSL/issues/11261). Inside the container that link
   points at nothing. Microsoft's guide for containers says Wayland needs `/mnt/wslg`
   mounted, and X11 only `/tmp/.X11-unix`, which the Makefile has:
   https://github.com/microsoft/wslg/blob/main/samples/container/Containers.md

2. **winit does not fall back to X11.** If `WAYLAND_DISPLAY` is set and not empty it
   chooses Wayland, and a failure there is final (`src/platform_impl/linux/mod.rs` in
   winit 0.30.13; https://github.com/rust-windowing/winit/issues/4267). GTK (the wx and
   Tauri programs) tries X11 next, which would explain why only egui fails.

3. **Reproduced in this project's container**, with an X server and a `wayland-0` link
   to the missing `/mnt/wslg/runtime-dir/wayland-0`:

   | `WAYLAND_DISPLAY` | Result |
   | -- | -- |
   | `wayland-0` | exits: `WinitEventLoop(... WaylandError(Connection(NoCompositor)))` |
   | empty | the program runs, on X11 |

   The image has the Wayland, EGL and xkbcommon libraries, so a missing library is not
   the cause.

**Not proven:** this was not run on WSL. The maintainer's exact message would settle it:
`NoCompositor` is this cause.

## Check on WSL first

[HOST], in the WSL terminal, from `rust/`:

```
ls -l $XDG_RUNTIME_DIR/$WAYLAND_DISPLAY
make egui
make egui WAYLAND_DISPLAY=
```

The first should show a link into `/mnt/wslg`. The second should now open the window. If
it does not, note the message; the third runs egui on X11 whatever the socket does.

## Possible fixes

| Fix | For | Against |
| -- | -- | -- |
| **A. Mount `/mnt/wslg` when it exists, and pass `WAYLAND_DISPLAY` only when its socket exists (approved)** | Follows Microsoft's guide; egui uses Wayland; a machine with no working Wayland gets X11. | Two lines in each Makefile. |
| B. Pass an empty `WAYLAND_DISPLAY` on WSL | One line; X11 works there today. | Gives up Wayland on WSL for every program. |
| C. Make the egui program retry with X11 | Works however it is started. | winit counts the failed attempt as its one event loop, so the choice must be made before starting; and it fixes one program only. |
| D. Build eframe without Wayland | Simple. | Loses Wayland on Linux desktops. |

The change is `WAYLAND_FLAGS_FOR_CONTAINER` in the three Makefiles.

Not tested on WSL. If the window then opens but fails to draw, the next thing to look at
is OpenGL: the same guide lists `/dev/dxg` and `/usr/lib/wsl` for the GPU.

## State

1. Done: the change in `rust/Makefile`, `python/Makefile` and `cpp/Makefile`.
2. Done, in the sandbox: with a `wayland-0` link that points at nothing, as on WSL,
   `WAYLAND_DISPLAY` was not passed and egui opened its window on X11.
3. Left, [HOST], by the maintainer: the check above on WSL, where a plain `make egui`
   should now open the window, then `make egui` on a Linux desktop. Archive this after.

## Decisions

By William Emerison Six <billsix@gmail.com>, 2026-12-23:

1. Fix A is approved.
2. The check on WSL is still to be done, on another computer. It does not hold up the
   change; it decides whether the change cured the problem, so this task stays open
   until then.

**How A is done changed the same day.** The Makefiles mounted all of `$XDG_RUNTIME_DIR`,
which also holds the host's ssh and gpg agent sockets, and those must never enter a
container (github.com/billsix/runClaudeInContainer
`tasks/archive/2026/12/23/mount-only-the-display-and-sound-sockets.md`). So they mount
the Wayland socket by itself, following WSL's link, instead of that directory plus
`/mnt/wslg`. The container sees the same socket either way, and `WAYLAND_DISPLAY` is
still set only when it exists.
