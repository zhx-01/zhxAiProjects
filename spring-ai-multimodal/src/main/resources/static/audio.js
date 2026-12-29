// 浏览器录音格式各异。先降采样，再写标准的单声道 PCM WAV。
async function waveFile(buffer) {
  const length = Math.max(1, Math.min(480000, Math.round(buffer.duration * 16000)));
  const offline = new OfflineAudioContext(1, length, 16000);
  const source = offline.createBufferSource();
  source.buffer = buffer;
  source.connect(offline.destination);
  source.start();
  const samples = (await offline.startRendering()).getChannelData(0);
  const data = new DataView(new ArrayBuffer(44 + length * 2));
  const ascii = (at, text) => [...text].forEach((c,i) => data.setUint8(at+i,c.charCodeAt(0)));
  const u16 = (at,n) => data.setUint16(at,n,true);
  const u32 = (at,n) => data.setUint32(at,n,true);
  ascii(0,'RIFF'); u32(4,36+length*2); ascii(8,'WAVEfmt ');
  u32(16,16); u16(20,1); u16(22,1); u32(24,16000); u32(28,32000);
  u16(32,2); u16(34,16); ascii(36,'data'); u32(40,length*2);
  samples.forEach((v,i) => data.setInt16(44+i*2,Math.max(-1,Math.min(1,v))*32767,true));
  return new File([data.buffer],'录音.wav',{type:'audio/wav'});
}

async function startRecording(onDone,onError) {
  const stream = await navigator.mediaDevices.getUserMedia({audio:true});
  const close = () => stream.getTracks().forEach(track => track.stop());
  try {
    const recorder = new MediaRecorder(stream);
    const parts = [];
    recorder.ondataavailable = e => parts.push(e.data);
    const timer = setTimeout(() => {
      if (recorder.state === 'recording') recorder.stop();
    },30000);
    recorder.onstop = async () => {
      close();
      clearTimeout(timer);
      const context = new AudioContext();
      try {
        const bytes = await new Blob(parts).arrayBuffer();
        const decoded = await context.decodeAudioData(bytes);
        onDone(await waveFile(decoded));
      } catch { onError(); }
      finally { await context.close(); }
    };
    recorder.start();
    return recorder;
  } catch (e) { close(); throw e; }
}
