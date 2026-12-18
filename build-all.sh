#!/bin/sh
set -e
for mc in $(ls versions); do
	./gradlew build -Pmc=$mc
	./gradlew -p paper build -Pmc=$mc
done
