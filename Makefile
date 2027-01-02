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

# Every clone that ran a target once refuses to push a private address. In a worktree .git is a file.
ifneq ($(wildcard .git),)
$(shell [ "$$(git config core.hooksPath)" = scripts/hooks ] || git config core.hooksPath scripts/hooks)
endif

NOUNS := back code copies files format full game java kotlin pack publish record rules scripts server services together types words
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
	rm -f "$(INSTANCE)/geode/live/kit.jar" "$(INSTANCE)/geode/live/geode-code.jar" "$(INSTANCE)/geode/modules/"live-*.jar "$(INSTANCE)/geode/values/"*.json

live: ## Put the code into the open game without a restart
	$(GRADLE) codeJar
	scripts/live "$(INSTANCE)"

clean: ## Remove build output
	$(GRADLE) clean

##@ Quality
# Scripts have no ending, so their first line tells what they are.
by_shebang = git grep -lE '^\#!.*$(1)' -- scripts pack textures | xargs -r awk 'FNR == 1 && /^\#!/ {print FILENAME}'
.PHONY: fmt lint quick check/copies check/format check/java check/kotlin check/rules check/scripts check/types check/words
fmt: ## Format Kotlin, Java, Python and Nix files
	git ls-files -zco --exclude-standard '*.kt' '*.kts' | xargs -0r $(DEV) ktlint --format --log-level=error
	git ls-files -zco --exclude-standard '*.nix' | xargs -0r $(DEV) nixfmt
	git ls-files -zco --exclude-standard '*.java' | xargs -0r $(DEV) google-java-format --aosp --replace
	$(call by_shebang,python) | xargs -r $(DEV) ruff format --quiet

check/format: ## Fail on unformatted files
	git ls-files -zco --exclude-standard '*.kt' '*.kts' | xargs -0r $(DEV) ktlint --log-level=error
	git ls-files -zco --exclude-standard '*.nix' | xargs -0r $(DEV) nixfmt --check
	git ls-files -zco --exclude-standard '*.java' | xargs -0r $(DEV) google-java-format --aosp --dry-run --set-exit-if-changed
	$(call by_shebang,python) | xargs -r $(DEV) ruff format --check --quiet

# Empty `BASELINE=--create-baseline` writes the lists of known findings again. Only for when it got shorter.
BASELINE ?=
check/kotlin: ## Fail on new tangled, long or unused Kotlin code
	$(DEV) detekt --all-rules --parallel --config detekt.yml --baseline detekt-baseline.xml $(BASELINE) --input mod --excludes '**/build/**,**/run/**'

# The size is just above the longest copy of today, so it may only fall.
check/copies: ## Fail on copied Kotlin or Java code
	$(DEV) pmd cpd --language kotlin --minimum-tokens 62 --dir mod/src/client/kotlin --dir mod/modules
	$(DEV) pmd cpd --language java --minimum-tokens 56 --dir mod/src/client/java

check/java: ## Fail on tangled or careless Java code
	$(DEV) pmd check --no-progress --cache mod/build/pmd.cache --rulesets pmd-java.xml --dir mod/src/client/java

check/types: ## Kotlin rules that need the compiled classes; half a minute, so only CI runs it
	$(GRADLE) detektTypes $(if $(BASELINE),-PnewBaseline)

check/words: ## Fail on spelling mistakes, secrets and private addresses in new commits, and on mistakes in the workflows
	$(DEV) scripts/tools check
	$(DEV) typos
	$(DEV) gitleaks git --no-banner --redact .
	$(DEV) scripts/addresses
	git ls-files -zco --exclude-standard '.github/workflows/*.yml' | xargs -0r $(DEV) actionlint -shellcheck=

check/rules: ## Fail when the count of a broken rule is not at its limit
	$(DEV) python3 -I scripts/rules

check/scripts: ## Lint of the shell and Python scripts, and their tests
	$(call by_shebang,(bash|/sh)) | xargs -r $(DEV) shellcheck
	$(call by_shebang,python) | xargs -r $(DEV) ruff check --quiet
	$(DEV) python3 scripts/release_test.py --buffer
	$(DEV) python3 -B scripts/game_test.py --buffer
	$(DEV) python3 -B scripts/game_tests_test.py --buffer
	$(DEV) python3 -B scripts/rules_test.py --buffer
	$(DEV) python3 -B scripts/proof_test.py --buffer
	$(DEV) python3 -B scripts/addresses_test.py --buffer

check/server: ## The server alone: format, generated code, web page, lint, tests with a Postgres in Docker
	nix develop .#server -c scripts/server-check

check/back: ## The last server that went online still runs on the tables of this one; REF=<commit> for another one
	nix develop .#server -c scripts/server-back $(REF)

check/services: ## All parts of the server on one virtual machine: each runs, and a new one leaves the others as they are
	nix build --no-link --print-build-logs .#checks.x86_64-linux.services

lint: ## Compile everything with warnings as errors
	$(GRADLE) classes testClasses gametestClasses -PwarningsAsErrors

quick: ## Format, spelling, secrets, workflow, script, Kotlin and rule checks; no compile
	@# One shell for all of them: each start of the dev shell costs time.
	$(DEV) $(MAKE) DEV= -j7 --output-sync=target check/copies check/format check/java check/kotlin check/rules check/scripts check/words

##@ Tests
.PHONY: test test/game test/pack test/record test/together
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

test/together: ## The client of the mod against the real server, with a Postgres in Docker and a fake Mojang
	scripts/together-test

test/pack: ## Speed run with the whole pack; NAME=<run> ARGS=-PwithoutGeode for the baseline
	python3 pack/sync.py $(MODS)
	$(MAKE) LOWPRIO=0 bench

test/record: ## Whole pack on a local server: ReplayMod records each visit and asks nothing
	python3 pack/sync.py $(MODS)
	$(GAME) ../scripts/headless 150 ./gradlew --console=plain runPack -Ponly=RecordTest $(ARGS)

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
# A tag runs both in .github/workflows/release.yml; TAG is its name there. Make never puts it in a shell line.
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
