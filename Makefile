SHELL := /bin/bash
ADB ?= adb
APK ?= app/build/outputs/apk/debug/app-debug.apk
GRADLE ?= ./gradlew
.PHONY: setup build test lint web-dev simulate install logs diagnostics release pair connect forward e2e

setup:
	@command -v java >/dev/null && command -v npm >/dev/null
	@if command -v sdkmanager >/dev/null; then sdkmanager "platforms;android-35" "build-tools;35.0.0" "platform-tools"; fi
	npm ci --prefix web
	$(GRADLE) --version

build:
	$(GRADLE) :app:assembleDebug

test:
	$(GRADLE) :core:test :app:testDebugUnitTest
	npm test --prefix web

lint:
	$(GRADLE) :app:lintDebug
	cd web && npx tsc --noEmit

simulate:
	npm run build --prefix web
	$(GRADLE) --console=plain :core:simulate

web-dev:
	npm run dev --prefix web -- --host 127.0.0.1

e2e:
	bash scripts/e2e.sh

pair:
	$(ADB) pair "$(PHONE)"

connect:
	$(ADB) connect "$(PHONE)"

install:
	$(ADB) get-state
	$(ADB) install -r "$(APK)"

logs:
	@pid="$$($(ADB) shell pidof -s com.abdulali.powermonitor | tr -d '\r')"; \
	test -n "$$pid" && $(ADB) logcat --pid="$$pid"

forward:
	$(ADB) forward tcp:9443 tcp:9443

diagnostics:
	@mkdir -p build
	@umask 077; tools/upsctl export > build/diagnostics.json
	@echo "Saved build/diagnostics.json"

release:
	@test -n "$$PM_KEYSTORE" || { echo 'Configure PM_KEYSTORE first. See docs/ubuntu.md'; exit 1; }
	$(GRADLE) :app:assembleRelease
