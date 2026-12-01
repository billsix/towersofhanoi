FROM registry.fedoraproject.org/fedora:45

# Root image of hanoi: the BOOK layer (Sphinx + TeX Live) after the per-language split.
# The language toolchains moved to the self-contained subprojects (python/ and rust/,
# each with its own Dockerfile/Makefile). This image builds the Sphinx book, which needs
# Python 3 + the hanoigame package (for the by-hand page generator / drift guard) and the
# docs toolchain.

ARG BUILD_DOCS=0

# System-package installation lives in per-group scripts (entrypoint/0N-install-*.sh),
# host-runnable with no container runtime; WHICH optional groups run is decided here by
# the ARG `if` blocks. The dnf cache mount + keepcache stay in the Dockerfile.
# 01-install-base.sh also does `dnf upgrade`.

RUN --mount=type=bind,source=entrypoint/01-install-base.sh,target=/usr/local/bin/01-install-base.sh \
    --mount=type=bind,source=entrypoint/02-install-docs.sh,target=/usr/local/bin/02-install-docs.sh \
    --mount=type=cache,target=/var/cache/libdnf5 \
     --mount=type=cache,target=/var/lib/dnf \
     echo "keepcache=True" >> /etc/dnf/dnf.conf && \
     /usr/local/bin/01-install-base.sh && \
     if [ "$BUILD_DOCS" = "1" ]; then /usr/local/bin/02-install-docs.sh; fi && \
     echo "make docs" >> ~/.bash_history

# The book pulls code listings from python/src and runs the hanoigame package / the
# by-hand generator, so install the Python deps (wxPython from dnf, so strip it here).
# requirements.txt is bind-mounted into the RUN, so it is not left in the image.
# The uv cache mount is a different filesystem from the image layer, so uv must copy
# rather than hardlink (it warns otherwise); the copy is what the layer needs anyway.
ENV UV_LINK_MODE=copy
RUN  --mount=type=bind,source=python/requirements.txt,target=/requirements.txt \
     --mount=type=cache,target=/root/.cache/uv \
     grep -v -i wxpython /requirements.txt > /requirements-nowx.txt && \
     uv pip install --system -r /requirements-nowx.txt && \
     rm /requirements-nowx.txt

COPY entrypoint/.bashrc /root/
COPY entrypoint/entrypoint.sh /entrypoint.sh
COPY entrypoint/format.sh /format.sh
COPY entrypoint/type-check.sh /type-check.sh

RUN echo "export PS1='>'" >> ~/.bashrc

ENTRYPOINT ["/entrypoint.sh"]
