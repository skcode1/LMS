import Snowfall from "react-snowfall";

export default function LogisticsCanopyBackground() {
  return (
    <div
      aria-hidden="true"
      className="fixed inset-0 z-0 pointer-events-none overflow-hidden"
      style={{ backgroundColor: "#0C2A3A" }}
    >
      {/* Winter Cabin & Pine Forest Backdrop */}
      <img
        src="/images/40f5a796b9604c11bb535c8ae8596ee0.jpg"
        alt=""
        className="w-full h-full object-cover object-center opacity-[0.32]"
        style={{
          filter: "grayscale(30%) contrast(108%) brightness(90%)",
        }}
      />

      {/* Harbour Navy Atmospheric Vignette */}
      <div
        className="absolute inset-0"
        style={{
          background:
            "radial-gradient(circle at 50% 42%, rgba(12, 42, 58, 0.30) 0%, rgba(12, 42, 58, 0.65) 65%, rgba(8, 28, 40, 0.88) 100%)",
        }}
      />

      {/* Live Snowfall Motion Layer */}
      <Snowfall
        color="#E2E9E2"
        snowflakeCount={80}
        radius={[1.0, 3.2]}
        speed={[0.4, 1.4]}
        wind={[-0.3, 0.6]}
        style={{
          position: "fixed",
          width: "100vw",
          height: "100vh",
          zIndex: 1,
          pointerEvents: "none",
          opacity: 0.8,
        }}
      />
    </div>
  );
}
