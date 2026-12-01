(function(root,factory){
  var api=factory();
  if(typeof module==='object'&&module.exports)module.exports=api;
  if(root)root.RoozPlayerControl=api;
})(typeof window!=='undefined'?window:null,function(){
  'use strict';
  var menus={captions:['getCaptionsList','getCurrentCaptions','setCurrentCaptions'],audio:['getAudioTracks','getCurrentAudioTrack','setCurrentAudioTrack'],quality:['getQualityLevels','getCurrentQuality','setCurrentQuality']};
  var hiddenSiteControls=new WeakMap();
  function list(p,kind){try{var value=p[menus[kind][0]]();return Array.isArray(value)?value:[];}catch(_){return [];}}
  function time(p,getter){try{var value=Number(p[getter]());return Number.isFinite(value)?value:null;}catch(_){return null;}}
  function fail(code){return {ok:false,ready:false,code:code};}
  function execute(win,request){
    request=request||{};
    var p,state;
    try{
      if(!win||typeof win.jwplayer!=='function')return fail('not-ready');
      var element=win.document&&win.document.querySelector('.jwplayer');
      var video=element&&typeof element.querySelector==='function'&&element.querySelector('video');
      if(video&&video.error){
        if(video.error.code===2)return fail('media-network');
        if(video.error.code===3||video.error.code===4)return fail('media-format');
      }
      p=element&&element.id?win.jwplayer(element.id):win.jwplayer();
      if(!p||typeof p.getState!=='function')return fail('not-ready');
      state=p.getState();
      if(['idle','playing','paused','buffering','complete'].indexOf(state)<0)return fail(state==='error'?'player-error':'not-ready');
      var action=request.action;
      if(action==='status'){
        if(typeof p.play!=='function'||typeof p.pause!=='function')return fail('not-ready');
        var duration=time(p,'getDuration'),position=time(p,'getPosition');
        var timelineReady=duration!==null&&position!==null;
        var nativeControls=timelineReady&&state!=='idle'&&state!=='buffering'&&request.keepSiteControls!==true;
        var status={ok:true,ready:true,state:state,nativeControls:nativeControls,position:position,duration:duration>0?duration:0,
          capabilities:{play:true,seek:timelineReady&&typeof p.seek==='function'&&duration>0,
          captions:list(p,'captions').length>0&&typeof p.setCurrentCaptions==='function',audio:list(p,'audio').length>0&&typeof p.setCurrentAudioTrack==='function',quality:list(p,'quality').length>0&&typeof p.setCurrentQuality==='function',speed:typeof p.setPlaybackRate==='function'}};
        try{
          if(typeof p.setControls!=='function')status.nativeControls=false;
          else if(Boolean(hiddenSiteControls.get(p))!==nativeControls){
            p.setControls(!nativeControls);
            hiddenSiteControls.set(p,nativeControls);
          }
        }catch(_){status.nativeControls=false;}
        return status;
      }
      if(action==='menu'||action==='select'){
        var spec=menus[request.kind];if(!spec||typeof p[spec[2]]!=='function')return fail('unavailable');
        var items=list(p,request.kind);if(!items.length)return fail('unavailable');
        if(action==='menu')return {ok:true,items:items.map(function(item,index){var label=typeof item==='string'?item:item&&(item.label||item.name||item.language);return {label:String(label||('گزینهٔ '+(index+1))).slice(0,200),index:index};}),selected:typeof p[spec[1]]==='function'?p[spec[1]]():-1};
        if(!Number.isInteger(request.index)||request.index<0||request.index>=items.length)return fail('invalid-selection');
        p[spec[2]](request.index);return {ok:true};
      }
      if(action==='play'||action==='toggle'&&state!=='playing'&&state!=='buffering'){if(typeof p.play!=='function')return fail('unavailable');p.play(true);}
      else if(action==='pause'||action==='toggle'){if(typeof p.pause!=='function')return fail('unavailable');p.pause(true);}
      else if(action==='seekBy'||action==='seekTo'){
        var total=Number(p.getDuration()),seconds=Number(request.seconds),current=Number(p.getPosition());
        if(!Number.isFinite(total)||total<=0||!Number.isFinite(seconds)||!Number.isFinite(current)||typeof p.seek!=='function')return fail('unavailable');
        p.seek(Math.max(0,Math.min(total,action==='seekBy'?current+seconds:seconds)));
      }else if(action==='rate'){
        if([0.75,1,1.25,1.5,2].indexOf(request.rate)<0||typeof p.setPlaybackRate!=='function')return fail('unavailable');
        p.setPlaybackRate(request.rate);
      }else return fail('invalid-command');
      return {ok:true};
    }catch(_){return fail('command-failed');}
  }
  return {execute:execute};
});
