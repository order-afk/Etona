#!/usr/bin/env bash
#
# After a failed build: does a Maven repository refuse this runner right now?
# Gradle hides that. If Maven Central answers 429 (too many requests), Gradle
# only says "Plugin [id: ...] was not found". Never fails the job itself.
set -uo pipefail

check() {
    local name="$1" url="$2" status
    status="$(curl --silent --output /dev/null --location --max-time 15 --write-out '%{http_code}' "$url")"
    if [ "$status" = 200 ]; then
        echo "$name: 200"
    else
        echo "::warning title=$name answers $status::If the build could not find a plugin or dependency, this is probably the reason, not the code. Run the failed job again."
    fi
}

check 'Maven Central' https://repo.maven.apache.org/maven2/junit/junit/4.13.2/junit-4.13.2.pom
check 'Google Maven' https://dl.google.com/dl/android/maven2/master-index.xml
check 'Gradle Plugin Portal' https://plugins.gradle.org/m2/org/jetbrains/kotlin/android/org.jetbrains.kotlin.android.gradle.plugin/maven-metadata.xml
exit 0
