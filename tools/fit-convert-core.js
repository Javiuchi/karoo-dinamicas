// Conversor de FIT de la extensión Dinámicas (Karoo) a campos nativos de Garmin.
//
// La extensión graba la fase de potencia como developer fields porque karoo-ext no puede escribir los
// campos FIT que son listas (record 69-72, session/lap 116-121 y 102-107). Este código lee el FIT del
// Karoo y reescribe esos datos en los campos nativos, para que Garmin Connect y otras plataformas los
// traten como los de un Edge. No toca el resto del fichero.
//
// Uso: convertFit(sdk, bytes) -> { bytes, report }   (sdk = { Decoder, Encoder, Stream, Profile })

const STANDING = new Set([1, 3]); // rider_position_type: standing, transition_to_standing

function circularMean(values) {
  let s = 0, c = 0, n = 0;
  for (const d of values) {
    if (d == null || Number.isNaN(d)) continue;
    const r = (d * Math.PI) / 180;
    s += Math.sin(r); c += Math.cos(r); n++;
  }
  if (n === 0) return null;
  const m = (Math.atan2(s, c) * 180) / Math.PI;
  return (m + 360) % 360;
}

function mean(values) {
  const v = values.filter((x) => x != null && !Number.isNaN(x));
  return v.length ? v.reduce((a, b) => a + b, 0) / v.length : null;
}

// Grados -> valor que el SDK escalará (0,7111 = 256/360). 360 se pliega a 0 para no desbordar uint8.
function angle(d) {
  if (d == null || Number.isNaN(d)) return null;
  const a = ((d % 360) + 360) % 360;
  return a >= 359.5 ? 0 : a;
}

function pair(a, b) {
  const x = angle(a), y = angle(b);
  return x == null || y == null ? null : [x, y];
}

const DEV = {
  lpps: "left_power_phase_start", lppe: "left_power_phase_end",
  lppps: "left_power_phase_peak_start", lpppe: "left_power_phase_peak_end",
  rpps: "right_power_phase_start", rppe: "right_power_phase_end",
  rppps: "right_power_phase_peak_start", rpppe: "right_power_phase_peak_end",
  pos: "rider_position",
};
const CONVERTED = new Set([DEV.lpps, DEV.lppe, DEV.lppps, DEV.lpppe, DEV.rpps, DEV.rppe, DEV.rppps, DEV.rpppe]);

/** Estadísticas de dinámicas de un conjunto de records ya normalizados. */
function stats(rows) {
  const ped = rows.filter((r) => (r.power ?? 0) > 0 || (r.cadence ?? 0) > 0);
  const col = (k) => ped.map((r) => r[k]);
  const pp = (s, e) => {
    const a = circularMean(col(s)), b = circularMean(col(e));
    return a == null || b == null ? null : pair(a, b);
  };
  const withPos = ped.filter((r) => r.pos != null);
  const seated = withPos.filter((r) => !STANDING.has(r.pos));
  const standing = withPos.filter((r) => STANDING.has(r.pos));
  let standCount = 0, last = null;
  for (const r of withPos) {
    const st = STANDING.has(r.pos);
    if (st && last !== true) standCount++;
    last = st;
  }
  const maxOf = (rs) => (rs.length ? Math.max(...rs.map((r) => r.power ?? 0)) : null);
  const round = (v) => (v == null ? null : Math.round(v));
  return {
    leftPP: pp("lpps", "lppe"), leftPPP: pp("lppps", "lpppe"),
    rightPP: pp("rpps", "rppe"), rightPPP: pp("rppps", "rpppe"),
    leftPco: round(mean(col("lpco"))), rightPco: round(mean(col("rpco"))),
    hasPosition: withPos.length > 0,
    timeStanding: standing.length, // 1 record = 1 s
    standCount,
    avgPowerPosition: [round(mean(seated.map((r) => r.power))) ?? 0, round(mean(standing.map((r) => r.power))) ?? 0],
    maxPowerPosition: [maxOf(seated) ?? 0, maxOf(standing) ?? 0],
    avgCadencePosition: [round(mean(seated.map((r) => r.cadence))) ?? 0, round(mean(standing.map((r) => r.cadence))) ?? 0],
  };
}

function applySummary(msg, s, prefix) {
  // prefix: "" para session (avgLeftPowerPhase…), igual para lap (mismos nombres en el perfil).
  let changed = 0;
  const set = (k, v) => {
    if (v == null) return;
    msg[prefix + k] = v;
    changed++;
  };
  set("avgLeftPowerPhase", s.leftPP);
  set("avgLeftPowerPhasePeak", s.leftPPP);
  set("avgRightPowerPhase", s.rightPP);
  set("avgRightPowerPhasePeak", s.rightPPP);
  if (msg.avgLeftPco == null) set("avgLeftPco", s.leftPco);
  if (msg.avgRightPco == null) set("avgRightPco", s.rightPco);
  if (s.hasPosition) {
    if (msg.timeStanding == null) set("timeStanding", s.timeStanding);
    if (msg.standCount == null) set("standCount", s.standCount);
    set("avgPowerPosition", s.avgPowerPosition);
    set("maxPowerPosition", s.maxPowerPosition);
    set("avgCadencePosition", s.avgCadencePosition);
  }
  return changed;
}

export function convertFit(sdk, bytes, { keepDeveloperFields = false } = {}) {
  const { Decoder, Encoder, Stream, Profile } = sdk;
  const stream = Stream.fromByteArray(bytes);
  const decoder = new Decoder(stream);
  if (!decoder.isFIT()) throw new Error("El fichero no es un FIT.");
  if (!decoder.checkIntegrity()) throw new Error("El FIT está dañado (no pasa la comprobación de integridad).");

  const ordered = [];
  const fieldDescriptions = {};
  const { errors } = decoder.read({
    mesgListener: (mesgNum, message) => ordered.push([mesgNum, message]),
    fieldDescriptionListener: (key, developerDataIdMesg, fieldDescriptionMesg) => {
      fieldDescriptions[key] = { developerDataIdMesg, fieldDescriptionMesg };
    },
    mergeHeartRates: false,
  });
  if (errors && errors.length) throw new Error("No se pudo leer el FIT: " + errors[0].message);

  // Clave del developer field -> nombre
  const nameOf = {};
  for (const [key, { fieldDescriptionMesg }] of Object.entries(fieldDescriptions)) nameOf[key] = fieldDescriptionMesg.fieldName;

  const M = Profile.MesgNum;
  const rows = [];
  let recordsConverted = 0;

  for (const [num, msg] of ordered) {
    if (num !== M.RECORD) continue;
    const dev = {};
    for (const [k, v] of Object.entries(msg.developerFields ?? {})) if (nameOf[k]) dev[nameOf[k]] = v;
    const row = {
      t: msg.timestamp instanceof Date ? msg.timestamp.getTime() : msg.timestamp,
      power: msg.power, cadence: msg.cadence,
      lpco: msg.leftPco, rpco: msg.rightPco,
      lpps: dev[DEV.lpps], lppe: dev[DEV.lppe], lppps: dev[DEV.lppps], lpppe: dev[DEV.lpppe],
      rpps: dev[DEV.rpps], rppe: dev[DEV.rppe], rppps: dev[DEV.rppps], rpppe: dev[DEV.rpppe],
      pos: dev[DEV.pos],
    };
    rows.push(row);
    let any = false;
    const put = (field, v) => { if (v != null) { msg[field] = v; any = true; } };
    put("leftPowerPhase", pair(row.lpps, row.lppe));
    put("leftPowerPhasePeak", pair(row.lppps, row.lpppe));
    put("rightPowerPhase", pair(row.rpps, row.rppe));
    put("rightPowerPhasePeak", pair(row.rppps, row.rpppe));
    if (any) recordsConverted++;
    if (!keepDeveloperFields && msg.developerFields) {
      for (const k of Object.keys(msg.developerFields)) if (CONVERTED.has(nameOf[k])) delete msg.developerFields[k];
    }
  }

  // Resúmenes: actividad y vueltas, calculados a partir de los records.
  let sessions = 0, laps = 0;
  const tOf = (d) => (d instanceof Date ? d.getTime() : d);
  for (const [num, msg] of ordered) {
    if (num !== M.SESSION && num !== M.LAP) continue;
    const start = tOf(msg.startTime);
    const end = tOf(msg.timestamp);
    const subset = start != null && end != null ? rows.filter((r) => r.t >= start && r.t <= end) : rows;
    const s = stats(subset);
    const changed = applySummary(msg, s, "");
    if (!keepDeveloperFields && msg.developerFields) {
      for (const k of Object.keys(msg.developerFields)) {
        const n = nameOf[k] ?? "";
        if (n.startsWith("avg_left_power_phase") || n.startsWith("avg_right_power_phase")) delete msg.developerFields[k];
      }
    }
    if (changed) num === M.SESSION ? sessions++ : laps++;
  }

  const encoder = new Encoder({ fieldDescriptions });
  // Se reescriben todos los mensajes en su orden original (incluidos developer_data_id y
  // field_description, que el Encoder necesita ver antes de los valores de desarrollador).
  let skipped = 0;
  for (const [num, msg] of ordered) {
    try {
      encoder.onMesg(num, msg);
    } catch (e) {
      // Mensajes privados del fabricante que el perfil público no describe: se omiten.
      skipped++;
    }
  }
  const out = encoder.close();
  return {
    bytes: out,
    report: {
      records: rows.length,
      recordsConverted,
      sessions,
      laps,
      skipped,
      hasDynamics: recordsConverted > 0 || rows.some((r) => r.lpco != null || r.pos != null),
    },
  };
}
