import { Outlet } from 'react-router-dom'
import BrandLogo from '../components/common/BrandLogo'

export default function AuthLayout() {
  return (
    <div style={{ minHeight: '100vh', display: 'flex', flexDirection: 'column', background: '#f8f9ff' }}>
      <header style={{ background: '#fff', borderBottom: '1px solid #e5eeff', padding: '12px 32px', display: 'flex', alignItems: 'center', gap: 12 }}>
        <BrandLogo size={40} />
        <div style={{ lineHeight: 1.2 }}>
          <div style={{ fontWeight: 700, fontSize: 16 }}>LOGI<span style={{ color: '#0057c2' }}>STORAGE</span></div>
          
        </div>
      </header>

      <main style={{ flex: 1, display: 'grid', placeItems: 'center', padding: 24 }}>
        <Outlet />
      </main>

      <footer style={{ textAlign: 'center', padding: '0 24px 24px' }}>
      
      </footer>
    </div>
  )
}
