import { Decoder, Encoder, Stream, Profile } from "@garmin/fitsdk";
import { convertFit } from "../fit-convert-core.js";
import fs from "fs";
const M = Profile.MesgNum;
// --- FIT sintético parecido al del Karoo con la extensión
const devId = { developerDataIndex: 0, applicationVersion: 1, applicationId: Array(16).fill(1) };
const names = ["left_power_phase_start","left_power_phase_end","left_power_phase_peak_start","left_power_phase_peak_end",
 "right_power_phase_start","right_power_phase_end","right_power_phase_peak_start","right_power_phase_peak_end","rider_position"];
const fds = names.map((n,i)=>({ developerDataIndex:0, fieldDefinitionNumber:i, fitBaseTypeId: i===8? 2 : 136, fieldName:n, units: i===8? "" : "degrees" }));
const fieldDescriptions = {}; fds.forEach((fd,i)=> fieldDescriptions[i] = { developerDataIdMesg: devId, fieldDescriptionMesg: fd });
const enc = new Encoder({ fieldDescriptions });
const t0 = new Date("2026-12-01T09:00:00Z");
enc.onMesg(M.FILE_ID, { manufacturer: "hammerhead", product: 1, timeCreated: t0, type: "activity", serialNumber: 1234 });
enc.onMesg(M.DEVELOPER_DATA_ID, devId);
fds.forEach(fd => enc.onMesg(M.FIELD_DESCRIPTION, fd));
enc.onMesg(M.EVENT, { timestamp: t0, event: "timer", eventType: "start" });
const N = 600;
for (let i=0;i<N;i++){
  const ts = new Date(t0.getTime()+i*1000);
  const standing = (i>=200 && i<260) || (i>=400 && i<430);
  const dev = { 0: 12+(i%3), 1: 200+(i%5), 2: 60, 3: 140, 4: 350+(i%20), 5: 190, 6: 70, 7: 150, 8: standing?1:0 };
  enc.onMesg(M.RECORD, { timestamp: ts, power: standing? 400: 220, cadence: standing? 70: 90, leftPco: 3, rightPco: -2, developerFields: dev });
  if (i===200 || i===260 || i===400 || i===430) enc.onMesg(M.EVENT, { timestamp: ts, event: "riderPositionChange", eventType: "marker", data: standing?1:0 });
}
const tEnd = new Date(t0.getTime()+(N-1)*1000);
enc.onMesg(M.LAP, { timestamp: new Date(t0.getTime()+299000), startTime: t0, totalElapsedTime: 300, totalTimerTime: 300, messageIndex: 0 });
enc.onMesg(M.LAP, { timestamp: tEnd, startTime: new Date(t0.getTime()+300000), totalElapsedTime: 300, totalTimerTime: 300, messageIndex: 1 });
enc.onMesg(M.EVENT, { timestamp: tEnd, event: "timer", eventType: "stopAll" });
enc.onMesg(M.SESSION, { timestamp: tEnd, startTime: t0, totalElapsedTime: N, totalTimerTime: N, sport: "cycling", messageIndex: 0, timeStanding: 90, standCount: 2, avgLeftPco: 3, avgRightPco: -2 });
enc.onMesg(M.ACTIVITY, { timestamp: tEnd, numSessions: 1, totalTimerTime: N, type: "manual", event: "activity", eventType: "stop" });
const input = enc.close();
fs.writeFileSync(new URL("./karoo-sintetico.fit", import.meta.url), input);
// --- conversión
const { bytes, report } = convertFit({ Decoder, Encoder, Stream, Profile }, input);
fs.writeFileSync(new URL("./convertido.fit", import.meta.url), bytes);
console.log("informe", report, "bytes", input.length, "->", bytes.length);
// --- comprobación
const d = new Decoder(Stream.fromByteArray(bytes));
console.log("integridad", d.checkIntegrity());
const { messages, errors } = d.read();
console.log("errores", errors.length);
const r = messages.recordMesgs[0], r2 = messages.recordMesgs[370];
console.log("record0", r.leftPowerPhase, r.leftPowerPhasePeak, r.rightPowerPhase, r.rightPowerPhasePeak, r.leftPco, r.rightPco, "dev", r.developerFields);
console.log("record370", r2.rightPowerPhase);
const s = messages.sessionMesgs[0];
console.log("session", s.avgLeftPowerPhase, s.avgLeftPowerPhasePeak, s.avgRightPowerPhase, s.avgRightPowerPhasePeak, s.avgPowerPosition, s.maxPowerPosition, s.avgCadencePosition, s.timeStanding, s.standCount, s.avgLeftPco);
for (const l of messages.lapMesgs) console.log("lap", l.avgLeftPowerPhase, l.avgPowerPosition, l.timeStanding, l.standCount);
console.log("eventos posición", messages.eventMesgs.filter(e=>e.event==="riderPositionChange").map(e=>e.riderPosition ?? e.data));
console.log("fieldDescriptions", messages.fieldDescriptionMesgs.length);
