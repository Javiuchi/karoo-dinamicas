#!/bin/sh
# Regenera conversor-fit.html a partir de la plantilla y del código probado en fit-convert-core.js.
cd "$(dirname "$0")"
python3 - <<'PY'
t = open('conversor-template.html').read()
core = open('fit-convert-core.js').read().replace('export function convertFit', 'function convertFit')
open('conversor-fit.html', 'w').write(t.replace('/*__CORE__*/', core))
PY
