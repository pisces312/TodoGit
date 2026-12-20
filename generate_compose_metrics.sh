#!/bin/sh

./gradlew clean :app:compileGenericReleaseKotlin \
    --no-build-cache \
    -Pandroidx.enableComposeCompilerMetrics=true \
    -Pandroidx.enableComposeCompilerReports=true \
    -PcomposeMetrics=$(pwd)
