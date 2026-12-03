FROM registry.fedoraproject.org/fedora:45

# The Python subproject of hanoi (github.com/billsix/towersofhanoi): the hanoigame
# package and its three front-ends (hanoi-cli / hanoi / hanoi-gui). Self-contained --
# own image, own Makefile, own emacs set. The Sphinx book and workbook stay at the
# repo root (they are not a "language").

# USE_X_WINDOWS installs the X11/Wayland client libs (03-install-xwindows.sh) so the
# wxPython GUI (hanoi-gui) can open a window, and the GL stack (05-install-gl.sh) for the
# 3D front-end (hanoi-gl). Makefile defaults it to 1; a bare
# `podman build` stays lean (0). A lean MINIMAL_IMAGE build drops it.
ARG USE_X_WINDOWS=0
# USE_EMACS installs emacs + the vendored Python dev set (lsp-pyright over basedpyright).
# Makefile defaults it to 1; a bare `podman build` stays lean (0).
ARG USE_EMACS=0

# System-package installation lives in per-group scripts (entrypoint/0N-install-*.sh),
# host-runnable with no container runtime; the scripts take no options -- WHICH optional
# groups run is decided here by the ARG `if` blocks. The dnf cache mount + keepcache stay
# in the Dockerfile (build plumbing). 01-install-base.sh also does `dnf upgrade`.

RUN --mount=type=bind,source=entrypoint/01-install-base.sh,target=/usr/local/bin/01-install-base.sh \
    --mount=type=cache,target=/var/cache/libdnf5 \
     --mount=type=cache,target=/var/lib/dnf \
     echo "keepcache=True" >> /etc/dnf/dnf.conf && \
     /usr/local/bin/01-install-base.sh && \
     echo "hanoi" >> ~/.bash_history

# emacs BINARY + the lsp-pyright backend (basedpyright, pip, its own venv) only. The emacs dev PACKAGES are
# NOT compiled into the image: like github.com/billsix/modelviewprojection and
# github.com/billsix/geometricalgebra, they are vendored in the repo
# (entrypoint/dotfiles/.emacs.d/elpa, source-only, refreshed by `make update-emacs-packages`)
# and bind-mounted at `make shell` via the Makefile's ELPA_MOUNT -- so no slow MELPA
# download+compile ever runs during an image build, and package/config edits are live without a
# rebuild. emacs only runs under `make shell` (which always supplies that mount). Deliberate
# exception to "bake every dependency into the image": emacs is a dev convenience, not shipped.
RUN --mount=type=bind,source=entrypoint/04-install-emacs.sh,target=/usr/local/bin/04-install-emacs.sh \
    --mount=type=bind,source=entrypoint/install-basedpyright.sh,target=/usr/local/bin/install-basedpyright.sh \
    --mount=type=bind,source=entrypoint/basedpyright-requirements.txt,target=/usr/local/bin/basedpyright-requirements.txt \
    --mount=type=cache,target=/var/cache/libdnf5 \
     --mount=type=cache,target=/var/lib/dnf \
     if [ "$USE_EMACS" = "1" ]; then /usr/local/bin/04-install-emacs.sh; fi

RUN --mount=type=bind,source=entrypoint/03-install-xwindows.sh,target=/usr/local/bin/03-install-xwindows.sh \
    --mount=type=cache,target=/var/cache/libdnf5 \
     --mount=type=cache,target=/var/lib/dnf \
     if [ "$USE_X_WINDOWS" = "1" ]; then /usr/local/bin/03-install-xwindows.sh; fi

# The 3D front-end (hanoi-gl): GLFW + Mesa GL. Its own layer so a GL-list edit doesn't
# rebuild the X11/GTK one. Same USE_X_WINDOWS gate: a GL window needs the display libs.
RUN --mount=type=bind,source=entrypoint/05-install-gl.sh,target=/usr/local/bin/05-install-gl.sh \
    --mount=type=cache,target=/var/cache/libdnf5 \
     --mount=type=cache,target=/var/lib/dnf \
     if [ "$USE_X_WINDOWS" = "1" ]; then /usr/local/bin/05-install-gl.sh; fi

# Third-party Python deps: fetched + installed into a committed layer at build time
# (offline-rebuildable). wxPython comes from dnf (python3-wxpython4), so strip it from
# the pip set. The manifest is bind-mounted into the RUN (its content keys the layer's
# cache, and a source edit does not bust it).
# pip as root installs into /usr/local. pip's check for a newer pip needs the network,
# and the entry scripts run offline.
ENV PIP_DISABLE_PIP_VERSION_CHECK=1
RUN  --mount=type=bind,source=requirements.txt,target=/requirements.txt \
     --mount=type=cache,target=/root/.cache/pip \
     grep -v -i wxpython /requirements.txt > /requirements-nowx.txt && \
     pip install -r /requirements-nowx.txt && \
     rm /requirements-nowx.txt

COPY entrypoint/.bashrc /root/
COPY entrypoint/shell.sh /usr/local/bin/shell.sh
COPY entrypoint/entrypoint.sh /entrypoint.sh
COPY entrypoint/format.sh /format.sh
COPY entrypoint/type-check.sh /type-check.sh
# Bake the emacs config (init.el + helm.el + preferences.el). The config is baked, not mounted:
# `make shell` bind-mounts only the vendored elpa/ over /root/.emacs.d/elpa (the Makefile's
# ELPA_MOUNT), so package refreshes are live while config edits need a rebuild -- matching
# modelviewprojection/geometricalgebra. A no-mount emacs has the config but no packages, which is
# acceptable since emacs is only ever launched under `make shell`.
COPY entrypoint/dotfiles/.emacs.d/init.el entrypoint/dotfiles/.emacs.d/helm.el entrypoint/dotfiles/.emacs.d/preferences.el /root/.emacs.d/

# Bake the subproject's own source LATE (after the dep layer) at the SAME path the
# bind-mount uses, and install it editable + offline -- so a pulled image runs
# standalone while `make shell` overrides it via the live mount at /hanoi-python.
COPY . /hanoi-python
RUN pip install --no-deps --no-index --no-build-isolation -e /hanoi-python

# The interactive prompt / aliases / exit-format hook live in entrypoint/.bashrc (COPY'd
# above and bind-mounted by `make shell` so edits are live). No PS1 override here.

ENTRYPOINT ["/entrypoint.sh"]
