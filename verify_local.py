#!/usr/bin/env python3
"""Run credential-free parser/policy/transport fixtures with a JDK or --ecj JAR."""
from pathlib import Path
import argparse, subprocess
ROOT=Path(__file__).resolve().parent
p=argparse.ArgumentParser();p.add_argument('--ecj',type=Path);a=p.parse_args()
compiler=['java','-jar',str(a.ecj.resolve())] if a.ecj else ['javac']
out=ROOT/'build/verification';out.mkdir(parents=True,exist_ok=True)
base=ROOT/'app/src/main/java/com/personal/rozplaytv'
sources=[base/(x+'.java') for x in ['AccessPolicy','GithubRelease','GithubDownload','EpisodePlaylist','SitePolicy','SiteParser','SiteTransport','SiteRepository','PlayerStartupState','PlayerBufferState','AuthFlowState','PlayerPresentation','PlayerPointerState','RemoteCursorState']]+[ROOT/'tests/parser/ParserTest.java',ROOT/'tests/policy/PolicyTest.java',ROOT/'tests/integration/IntegrationTest.java',ROOT/'tests/integration/GithubReleaseTest.java',ROOT/'tests/integration/GithubDownloadTest.java',ROOT/'tests/access/AccessPolicyTest.java',ROOT/'tests/player/PlayerStartupTest.java',ROOT/'tests/player/EpisodePlaylistTest.java',ROOT/'tests/player/PlayerBufferTest.java',ROOT/'tests/auth/AuthFlowTest.java',ROOT/'tests/player/PlayerPresentationTest.java',ROOT/'tests/player/PlayerPointerTest.java',ROOT/'tests/player/RemoteCursorTest.java']
cp=str(ROOT/'libs/jsoup.jar')+':'+str(ROOT/'tests/json.jar')
subprocess.run(compiler+['-source','8','-target','8','-encoding','UTF-8','-cp',cp,'-d',str(out)]+list(map(str,sources)),check=True,cwd=ROOT)
for name in ['ParserTest','com.personal.rozplaytv.PolicyTest','IntegrationTest','com.personal.rozplaytv.GithubReleaseTest','com.personal.rozplaytv.GithubDownloadTest','com.personal.rozplaytv.AccessPolicyTest','com.personal.rozplaytv.PlayerStartupTest','com.personal.rozplaytv.EpisodePlaylistTest','com.personal.rozplaytv.PlayerBufferTest','com.personal.rozplaytv.AuthFlowTest','com.personal.rozplaytv.PlayerPresentationTest','com.personal.rozplaytv.PlayerPointerTest','com.personal.rozplaytv.RemoteCursorTest']:
 subprocess.run(['java','-Djava.io.tmpdir='+str(out),'-cp',str(out)+':'+cp,name],check=True,cwd=ROOT)
if (ROOT/'tests/ui').is_dir():
 for script in sorted((ROOT/'tests/ui').glob('*.test.js')):subprocess.run(['node',str(script)],check=True,cwd=ROOT)

subprocess.run(['python3',str(ROOT/'tests/native/player_button_layout.py')],check=True,cwd=ROOT)
