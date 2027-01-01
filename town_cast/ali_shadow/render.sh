#!/bin/bash
# render.sh <engine> <clip> <jobs> [segs...] : renders beats at 720x1280; finished beats are skipped
E=$1; C=$2; J=$3; shift 3; cd "$E"; export NO_HOLES=1
one() { i=$1; d=$C/segs/$i; [ -f $d/done ] && exit 0; mkdir -p $d
 # a stopped beat continues after its last frame (that one is rendered again in case it was cut off)
 n=$(ls $d/frames 2>/dev/null | wc -l); R=""; [ $n -gt 1 ] && R="--frames $n-$(python3 -c "import json;print(len(json.load(open('$d/bake.json'))['frames']))")"
 SEG=$i xvfb-run -a python3 bounce/run.py $C/story.py --fps 24 --res 720x1280 --samples 8 --blur 0 --sheet-only $R --out $d > $d/log 2>&1 && touch $d/done; echo "seg $i $(ls $d/frames | wc -l) frames $(date +%T) $([ -f $d/done ] && echo ok || echo FAILED)"; }
export -f one; export E C
printf '%s\n' ${@:-$(seq 0 15)} | xargs -P $J -I{} bash -c 'one {}'
