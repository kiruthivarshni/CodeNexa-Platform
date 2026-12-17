# CodeNexa Module 4, Phases E-G

## Install
1. Back up D:\Projects\CodeNexa (or commit it).
2. Extract this ZIP over it. application-dev.properties is deliberately not included, so yours is kept.
3. In analysis-config\eslint run `npm ci` only if node_modules is missing.
4. No database changes.
5. Set the key, then restart the IDE/terminal: `setx OPENAI_API_KEY "your-key"`
6. In codenexa-backend: `mvn clean test`, then `mvn spring-boot:run`.

## Optional settings (application-dev.properties)
codenexa.analysis.node=node
codenexa.analysis.eslint-dir=D:/Projects/CodeNexa/analysis-config/eslint
codenexa.ai.model=gpt-6-luna
codenexa.ai.hourly-limit=20

## Hardening done
Snapshot SHA-256 verified before analysis; secret-looking variables removed from analyzer processes;
analyzer memory and report size limits; in-code ESLint disable comments ignored; AI ownership check,
hourly limit, timeout, masking of common secrets (best effort), no key or response body in logs.

## Files
- Added: codenexa-backend/src/main/java/com/codenexa/analysis/AiExplanationService.java
- Modified: codenexa-backend/src/main/java/com/codenexa/analysis/AnalysisController.java
- Modified: codenexa-backend/src/main/java/com/codenexa/analysis/AnalysisEngine.java
- Modified: codenexa-backend/src/main/java/com/codenexa/analysis/AnalysisService.java
- Added: codenexa-backend/src/main/resources/analysis/eslint-xml.mjs
- Added: codenexa-backend/src/main/resources/application-dev.properties.example
- Modified: codenexa-backend/src/test/java/com/codenexa/analysis/AnalysisEngineTest.java
- Modified: codenexa-frontend/css/pages/analysis.css
- Modified: codenexa-frontend/js/api/analysisApi.js
- Modified: codenexa-frontend/js/pages/codeIntelligence.js

## Test results (Linux sandbox)
- AnalysisEngineTest: 3 passed (PMD 7.30.0, Checkstyle 14.5.0, ESLint 10.17.0, Node 22; test paths pointed at local installs)
- JavaScript syntax error, duplication and path with spaces: handled as expected
- Secret masking sample: passed
- Frontend JS syntax check: passed
- NOT compiled: Spring classes (AnalysisService, AnalysisController, AiExplanationService); no Maven dependencies here

## Pending tests (yours)
- mvn clean test and backend startup on Windows with Node 26
- Analyze Java-only, JavaScript-only and mixed versions; history, comparison, trends
- Explain with AI: success, no key, wrong key, limit, another user's issue ID
- Modules 1-3 regression; upload integration tests

## Limitations
- Only .js is analyzed (not .jsx, .ts, .mjs); *.min.js is skipped
- AI explanations are not saved; the hourly limit resets on restart
- Login lockout is in memory; no dependency vulnerability scan was run
