export type MetricKey =
  | "cpu_pct"
  | "cpu_temp"
  | "cpu_w"
  | "ram_pct"
  | "ram_gb"
  | "ping_ms"
  | "gpu_pct"
  | "gpu_temp"
  | "gpu_w"
  | "vram_pct"
  | "vram_gb"
  | "fps";

export type Metric = {
  key: MetricKey;
  label: string;
  unit: string;
  hot(v: number | null): boolean;
  fmt(v: number | null): string;
};

const int = (v: number | null) => (v === null ? "--" : String(Math.round(v)));
const one = (v: number | null) => (v === null ? "--" : v.toFixed(1));
const atLeast = (n: number) => (v: number | null) => v !== null && v >= n;
const never = () => false;

const m = (
  key: MetricKey,
  label: string,
  unit: string,
  hot: Metric["hot"] = never,
  fmt: Metric["fmt"] = int,
): Metric => ({ key, label, unit, hot, fmt });

export const METRICS: Metric[] = [
  m("cpu_pct", "CPU", "%", atLeast(95)),
  m("cpu_temp", "CPU", "°C", atLeast(90)),
  m("cpu_w", "CPU", "W"),
  m("ram_pct", "RAM", "%", atLeast(95)),
  m("ram_gb", "RAM", "GB", never, one),
  m("ping_ms", "PING", "ms", atLeast(80)),
  m("gpu_pct", "GPU", "%", atLeast(95)),
  m("gpu_temp", "GPU", "°C", atLeast(83)),
  m("gpu_w", "GPU", "W"),
  m("vram_pct", "VRAM", "%", atLeast(95)),
  m("vram_gb", "VRAM", "GB", never, one),
  m("fps", "FPS", "", (v) => v !== null && v < 30),
];
