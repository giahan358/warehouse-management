export default function BrandLogo({ size = 40 }) {
  return <img src="/logistorage-logo.png" alt="Logo LogiStorage" width={size} height={size}
    style={{ display: 'block', flexShrink: 0, objectFit: 'contain', borderRadius: Math.round(size / 5) }} />;
}
