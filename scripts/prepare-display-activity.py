#!/usr/bin/env python3
"""Build the small, source-controlled Android activity-brightness helper."""
import argparse
from pathlib import Path
import subprocess
import zipfile

parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument('--sdk',required=True,type=Path)
parser.add_argument('--build-tools',required=True)
parser.add_argument('--output',required=True,type=Path)
parser.add_argument('--work',required=True,type=Path)
args=parser.parse_args()
source=Path(__file__).resolve().parents[1]/'remote/DisplayActivity.java'
classes=args.work/'classes';dex=args.work/'dex'
classes.mkdir(parents=True,exist_ok=True);dex.mkdir(parents=True,exist_ok=True)
subprocess.run(['javac','--release','8','-encoding','UTF-8','-d',str(classes),str(source)],check=True)
subprocess.run([str(args.sdk/'build-tools'/args.build_tools/'d8'),'--min-api','21','--output',str(dex),str(classes/'cn/ohmyterm/scrcpy/remote/DisplayActivity.class')],check=True)
args.output.parent.mkdir(parents=True,exist_ok=True)
staged=args.output.with_suffix('.partial')
with zipfile.ZipFile(staged,'w',compression=zipfile.ZIP_DEFLATED) as archive:
    archive.writestr(zipfile.ZipInfo('classes.dex',date_time=(2026,1,1,0,0,0)),(dex/'classes.dex').read_bytes(),compress_type=zipfile.ZIP_DEFLATED)
staged.replace(args.output)
print('Display activity helper built from remote/DisplayActivity.java')
