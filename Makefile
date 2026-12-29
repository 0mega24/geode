# Geode: a SkyBlock mod, its modpack and its server. `make` or `make help` lists the targets.

SHELL := bash
.SHELLFLAGS := -euo pipefail -c
.DELETE_ON_ERROR:
.DEFAULT_GOAL := help
.SUFFIXES:
MAKEFLAGS += --warn-undefined-variables --no-builtin-rules --no-print-directory

# Every build and test runs at low CPU and IO priority, so the desktop stays usable while
# worktrees build. LOWPRIO=0 turns it off (benchmarks).
LOWPRIO ?= 1
ifeq ($(LOWPRIO),1)
$(shell renice -n 19 -p $$PPID >/dev/null 2>&1; ionice -c 3 -p $$PPID >/dev/null 2>&1)
endif
# Use the dev shell when not in it already.
IN_NIX_SHELL ?=
ifeq ($(IN_NIX_SHELL),)
DEV ?= nix develop -c
else
DEV ?=
endif

GRADLE := cd mod && $(DEV) ./gradlew --console=plain
# The game finds its libraries here; NixOS has no global library path.
GAME := cd mod && $(DEV) bash -c 'export LD_LIBRARY_PATH=$$GAME_LIBS; exec "$$@"' game
MODS := $(HOME)/.cache/geode/mods
# Name of a speed run: its numbers go to mod/run/pack/bench/<NAME>.json.
NAME ?= geode
# More Gradle flags, e.g. ARGS=-PwithoutGeode.
ARGS ?=

NOUNS := code files format full game pack publish scripts words
NOUN := $(firstword $(filter $(NOUNS),$(MAKECMDGOALS)))
.PHONY: $(NOUNS)
$(NOUNS):
	@:

.PHONY: help
help: ## List the targets
	@awk 'BEGIN {FS = ":.*##"} /^##@/ {printf "\n%s\n", substr($$0, 5)} /^[a-z\/-]+:.*##/ {sub("/", " ", $$1); printf "  make %-15s %s\n", $$1, $$2}' $(MAKEFILE_LIST)

##@ Build
.PHONY: build modules run install live clean
build: ## Jar in mod/build/libs
	$(GRADLE) assemble

modules: ## Rebuild the modules; a running game picks them up
	$(GRADLE) bundleModules

run: ## Open the game in a normal window with the dev build
	$(GAME) ./gradlew --console=plain runClient

INSTANCE := $(HOME)/.local/share/PrismLauncher/instances/Geode/minecraft
install: build ## Put the jar in the Geode instance; a running game keeps the old one until it restarts
	cp mod/build/libs/geode-26.3-*[0-9].jar "$(INSTANCE)/mods/geode.jar.new"
	mv "$(INSTANCE)/mods/geode.jar.new" "$(INSTANCE)/mods/geode.jar"
	# Code from "make live" would win over the new jar.
	rm -f "$(INSTANCE)/geode/live/kit.jar" "$(INSTANCE)/geode/modules/"live-*.jar "$(INSTANCE)/geode/values/"*.json

TRY ?=
live: ## Put the code into the open game without a restart; TRY="what to look at" asks you there
	$(GRADLE) kitJar
	scripts/live "$(INSTANCE)" "$(TRY)"

clean: ## Remove build output
	$(GRADLE) clean

##@ Quality
.PHONY: fmt lint quick check/format check/scripts check/words
fmt: ## Format Kotlin and Nix files
	git ls-files -zco --exclude-standard '*.kt' '*.kts' | xargs -0r $(DEV) ktlint --format --log-level=error
	git ls-files -zco --exclude-standard '*.nix' | xargs -0r $(DEV) nixfmt

check/format: ## Fail on unformatted files
	git ls-files -zco --exclude-standard '*.kt' '*.kts' | xargs -0r $(DEV) ktlint --log-level=error
	git ls-files -zco --exclude-standard '*.nix' | xargs -0r $(DEV) nixfmt --check

check/words: ## Fail on spelling mistakes and secrets, and on mistakes in the workflows
	$(DEV) scripts/tools check
	$(DEV) typos
	$(DEV) gitleaks git --no-banner --redact .
	git ls-files -zco --exclude-standard '.github/workflows/*.yml' | xargs -0r $(DEV) actionlint -shellcheck=

check/scripts: ## Tests of the release script
	$(DEV) python3 scripts/release_test.py --buffer

lint: ## Compile everything with warnings as errors
	$(GRADLE) classes testClasses gametestClasses -PwarningsAsErrors

quick: ## Format, spelling, secrets, workflow and script checks; no compile
	@# One shell for all of them: each start of the dev shell costs time.
	$(DEV) $(MAKE) DEV= -j3 --output-sync=target check/format check/scripts check/words

##@ Tests
.PHONY: test test/game test/pack
ifeq ($(NOUN),)
test: ## Unit tests
	$(GRADLE) test
else
test: test/$(NOUN)
endif

test/game: ## Scripted game tests on a hidden display; screenshots in mod/build/run/clientGameTest
	@# One test: ARGS=-Ponly=HudTest. A recording: ARGS="-Ponly=ReplayTest -Preplay=<file> -Pfrom=60 -Pto=120".
	$(GAME) ../scripts/headless 360 ./gradlew --console=plain runClientGameTest $(ARGS)
	scripts/speed

test/pack: ## Speed run with the whole pack; NAME=<run> ARGS=-PwithoutGeode for the baseline
	python3 pack/sync.py $(MODS)
	$(MAKE) LOWPRIO=0 bench

.PHONY: map
map: ## What the core offers and who uses it, in docs/map.md
	mkdir -p docs
	python3 -I scripts/map > docs/map.md

# The recording is mod/build/profile.jfr; TEST=<Test> profiles another test.
TEST ?= SpeedTest
.PHONY: profile
profile: ## Where the time and the memory of Geode go, method by method
	$(GAME) ../scripts/headless 200 ./gradlew --console=plain runClientGameTest -Ponly=$(TEST) -Pjfr=$(CURDIR)/mod/build/profile.jfr || true
	$(DEV) java scripts/Profile.java mod/build/profile.jfr docs/speed.csv mod/build/profile.html scripts/profile.html

.PHONY: bench
bench:
	$(GAME) ../scripts/headless 100 ./gradlew --console=plain runPack -Pbench=$(NAME) $(ARGS)
	cat mod/run/pack/bench/$(NAME).json

##@ Pack
.PHONY: instance sync refresh
instance: ## Make or repair the Prism instance "Geode"
	scripts/instance

sync: ## Download the pinned mods to the shared cache
	python3 pack/sync.py $(MODS)

refresh: ## List every mod and config file in the packwiz index; run it before a commit under pack/
	cd pack && $(DEV) packwiz refresh

##@ Release
# A tag on main runs both in .github/workflows/release.yml; TAG is its name there. Make never puts it in a shell line.
.PHONY: release release/files release/publish
release: release/$(or $(NOUN),files)

release/files: ## Jar, pack and Geode.zip of the last commit in build/release; publishes nothing
	$(DEV) python3 scripts/release.py check
	$(MAKE) check/code
	$(DEV) python3 scripts/release.py files

release/publish: ## Put build/release online for all players; only the workflow runs this
	python3 scripts/release.py publish

##@ Aggregate
.PHONY: check check/code check/full fix
ifeq ($(NOUN),)
check: quick check/code ## Merge gate: quick, lint, unit tests, jar
else
check: check/$(NOUN)
endif

check/code: ## Lint, unit tests and jar in one Gradle run
	$(GRADLE) classes testClasses gametestClasses test assemble -PwarningsAsErrors

check/full: check ## check plus the game tests (needs a graphics card)
	$(MAKE) test/game

fix: fmt ## Run every automatic fixer
	$(DEV) typos --write-changes
	@echo "Review the changes with 'git diff'"
