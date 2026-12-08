import { useState, useEffect, useCallback } from 'react';
import { QRCodeCanvas } from 'qrcode.react';
import { Shield, RefreshCw, Clock, AlertTriangle, Info, Zap, Lock, Copy } from 'lucide-react';
import toast from 'react-hot-toast';
import { useAuth } from '../../context/AuthContext';
import axiosInstance from '../../api/axiosInstance';
import Sidebar from '../../components/Sidebar';

/**
 * EmergencyQR — Patient's emergency QR code page.
 *
 * The QR code encodes ONLY a UUID token — never any medical data.
 * When scanned, a doctor/hospital staff can:
 *   1. Get instant critical info (blood group, allergies, emergency contact)
 *      from GENERAL_CHECKUP records — no approval needed, but audit-logged.
 *   2. Initiate a full break-glass request (patient ID pre-filled) —
 *      still requires dual-admin approval before records are accessible.
 *
 * Token refreshes every 24 hours. Patient can force-regenerate at any time.
 */
export default function EmergencyQR() {
  const { user } = useAuth();
  const [tokenData, setTokenData] = useState(null);
  const [loading, setLoading] = useState(true);
  const [regenerating, setRegenerating] = useState(false);
  const [timeLeft, setTimeLeft] = useState('');

  const fetchToken = useCallback(async (forceNew = false) => {
    try {
      if (forceNew) {
        setRegenerating(true);
        // DELETE deactivates old token, then GET generates new one
        await axiosInstance.delete('/api/qr/token');
      }
      const res = await axiosInstance.get('/api/qr/token');
      setTokenData(res.data);
      if (forceNew) toast.success('New QR code generated — old QR is now invalid');
    } catch (err) {
      toast.error('Failed to load QR token');
    } finally {
      setLoading(false);
      setRegenerating(false);
    }
  }, []);

  useEffect(() => { fetchToken(); }, [fetchToken]);

  // Live countdown timer
  useEffect(() => {
    if (!tokenData?.expiresAt) return;
    const updateTimer = () => {
      const now = new Date();
      const expires = new Date(tokenData.expiresAt);
      const diffMs = expires - now;
      if (diffMs <= 0) {
        setTimeLeft('Expired');
        return;
      }
      const h = Math.floor(diffMs / 3600000);
      const m = Math.floor((diffMs % 3600000) / 60000);
      const s = Math.floor((diffMs % 60000) / 1000);
      setTimeLeft(`${h}h ${m}m ${s}s`);
    };
    updateTimer();
    const interval = setInterval(updateTimer, 1000);
    return () => clearInterval(interval);
  }, [tokenData]);

  const isExpired = tokenData && new Date(tokenData.expiresAt) < new Date();

  return (
    <div className="app-layout">
      <Sidebar />
      <main className="main-content">
        {/* Header */}
        <div className="page-header animate-fade-in">
          <h1 className="page-title" style={{
            backgroundImage: 'linear-gradient(135deg, #fc8181 0%, #f6ad55 100%)',
            WebkitBackgroundClip: 'text', backgroundClip: 'text', WebkitTextFillColor: 'transparent'
          }}>
            Emergency QR Code
          </h1>
          <p className="page-subtitle">
            Show this QR code to emergency medical staff — it encodes a secure token, never your medical data
          </p>
        </div>

        <div className="card-grid card-grid-2 animate-fade-in" style={{ alignItems: 'start' }}>

          {/* QR Code Card */}
          <div className="card" style={{ textAlign: 'center' }}>
            <div style={{
              display: 'flex', alignItems: 'center', gap: '8px',
              marginBottom: '20px', justifyContent: 'center'
            }}>
              <AlertTriangle size={20} style={{ color: 'var(--accent-danger)' }} />
              <h3 style={{ color: 'var(--accent-danger)', margin: 0 }}>Emergency Access QR</h3>
            </div>

            {loading ? (
              <div className="loading-overlay" style={{ minHeight: '260px' }}>
                <div className="spinner" />
                <span>Generating secure token...</span>
              </div>
            ) : tokenData ? (
              <>
                {/* QR Code rendered client-side — token string, not medical data */}
                <div style={{
                  display: 'inline-block',
                  padding: '16px',
                  background: isExpired ? 'rgba(252,129,129,0.1)' : 'white',
                  borderRadius: '16px',
                  border: isExpired
                    ? '3px solid var(--accent-danger)'
                    : '3px solid rgba(104,211,145,0.4)',
                  marginBottom: '16px',
                  opacity: isExpired ? 0.5 : 1,
                  filter: isExpired ? 'grayscale(1)' : 'none',
                  transition: 'all 0.3s ease',
                  position: 'relative',
                }}>
                  {isExpired && (
                    <div style={{
                      position: 'absolute', inset: 0, display: 'flex',
                      alignItems: 'center', justifyContent: 'center',
                      background: 'rgba(0,0,0,0.6)', borderRadius: '13px',
                      color: 'var(--accent-danger)', fontWeight: 700, fontSize: '1.2rem',
                      zIndex: 1
                    }}>
                      EXPIRED
                    </div>
                  )}
                  <QRCodeCanvas
                    value={tokenData.token}
                    size={220}
                    level="H"
                    includeMargin={false}
                    style={{ display: 'block' }}
                  />
                </div>

                {/* Expiry Timer */}
                <div style={{
                  display: 'flex', alignItems: 'center', justifyContent: 'center',
                  gap: '6px', marginBottom: '16px',
                  color: isExpired ? 'var(--accent-danger)' : 'var(--accent-warning)',
                  fontSize: '0.85rem', fontWeight: 600,
                }}>
                  <Clock size={14} />
                  {isExpired ? '⚠️ Token expired — regenerate QR' : `Valid for: ${timeLeft}`}
                </div>

                {/* Token preview (partial) */}
                <div style={{
                  background: 'rgba(255,255,255,0.04)',
                  borderRadius: '8px', padding: '8px 12px',
                  fontFamily: 'monospace', fontSize: '0.7rem',
                  color: 'var(--text-muted)', marginBottom: '8px',
                  border: '1px solid var(--border-glass)',
                }}>
                  Token: {tokenData.token.substring(0, 8)}••••••••••••••••••••••••••••{tokenData.token.slice(-4)}
                </div>

                {/* Dev-only: Copy full token for testing QR Scanner page */}
                {/* import.meta.env.DEV is true during `npm run dev`, stripped in production builds */}
                {import.meta.env.DEV && (
                  <button
                    className="btn btn-ghost btn-full btn-sm"
                    onClick={() => {
                      navigator.clipboard.writeText(tokenData.token);
                      toast.success('Token copied to clipboard (dev mode)');
                    }}
                    style={{
                      marginBottom: '16px', fontSize: '0.75rem',
                      border: '1px dashed rgba(104,211,145,0.4)',
                      color: 'var(--accent-success)',
                    }}
                  >
                    <Copy size={13} /> Copy Full Token (Dev Only)
                  </button>
                )}

                {/* Regenerate Button */}
                <button
                  className="btn btn-danger btn-full"
                  onClick={() => fetchToken(true)}
                  disabled={regenerating}
                  style={{ marginBottom: '8px' }}
                >
                  {regenerating
                    ? <><span className="spinner" /> Generating...</>
                    : <><RefreshCw size={15} /> Regenerate QR (Invalidates Current)</>
                  }
                </button>
                <p style={{ fontSize: '0.72rem', color: 'var(--text-muted)', margin: 0 }}>
                  Use this if you think your current QR was compromised
                </p>
              </>
            ) : (
              <div className="empty-state">
                <div className="empty-state-icon">⚠️</div>
                <div className="empty-state-title">Failed to load QR token</div>
              </div>
            )}
          </div>

          {/* Info Card */}
          <div style={{ display: 'flex', flexDirection: 'column', gap: '16px' }}>

            {/* Warning Banner */}
            <div className="alert alert-warning animate-fade-in">
              <AlertTriangle size={16} />
              <div>
                <strong>For Emergency Use Only</strong>
                <div style={{ fontSize: '0.8rem', marginTop: '4px' }}>
                  Show this QR code only to verified medical staff in genuine emergencies.
                  Every scan is permanently recorded in the tamper-proof audit trail.
                </div>
              </div>
            </div>

            {/* Mode 1: Critical Info */}
            <div className="card animate-fade-in" style={{ borderLeft: '3px solid var(--accent-warning)' }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: '8px', marginBottom: '10px' }}>
                <Zap size={18} style={{ color: 'var(--accent-warning)' }} />
                <h4 style={{ margin: 0, color: 'var(--accent-warning)' }}>Mode 1 — Instant Critical Info</h4>
              </div>
              <p style={{ fontSize: '0.82rem', color: 'var(--text-secondary)', margin: '0 0 8px' }}>
                Medical staff scan → immediately see your <strong>GENERAL_CHECKUP</strong> records
                (blood group, allergies, emergency contacts) without any approval.
              </p>
              <div className="alert" style={{ background: 'rgba(246,173,85,0.08)', border: '1px solid rgba(246,173,85,0.25)', fontSize: '0.75rem' }}>
                <Info size={12} />
                <span>To ensure critical info appears: upload a <strong>General Checkup</strong> record
                with your blood group, allergies, and emergency contact details.</span>
              </div>
            </div>

            {/* Mode 2: Full Break-Glass */}
            <div className="card animate-fade-in" style={{ borderLeft: '3px solid var(--accent-danger)' }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: '8px', marginBottom: '10px' }}>
                <Lock size={18} style={{ color: 'var(--accent-danger)' }} />
                <h4 style={{ margin: 0, color: 'var(--accent-danger)' }}>Mode 2 — Full Record Access</h4>
              </div>
              <p style={{ fontSize: '0.82rem', color: 'var(--text-secondary)', margin: '0 0 8px' }}>
                For complete record access, a <strong>hospital admin</strong> submits a break-glass request
                using your patient ID (pre-filled from the QR scan). A <strong>second admin</strong> must
                approve before any full records are accessible.
              </p>
              <div className="alert" style={{ background: 'rgba(252,129,129,0.08)', border: '1px solid rgba(252,129,129,0.25)', fontSize: '0.75rem' }}>
                <Shield size={12} />
                <span>Your privacy is protected by dual-admin approval even in emergencies.</span>
              </div>
            </div>

            {/* Security Facts */}
            <div className="card animate-fade-in">
              <div style={{ display: 'flex', alignItems: 'center', gap: '8px', marginBottom: '12px' }}>
                <Shield size={18} style={{ color: 'var(--accent-primary)' }} />
                <h4 style={{ margin: 0 }}>Security Facts</h4>
              </div>
              <ul style={{ listStyle: 'none', padding: 0, margin: 0, fontSize: '0.8rem', color: 'var(--text-secondary)' }}>
                {[
                  '🔐 QR encodes a UUID token — never your medical data',
                  '⏱️  Token expires automatically after 24 hours',
                  '📋 Every scan creates a permanent, tamper-proof audit entry',
                  '🔢 UUID v4 has 122 bits of randomness — brute-force infeasible',
                  '🔄 Regenerate anytime to invalidate the current QR code',
                ].map((fact, i) => (
                  <li key={i} style={{
                    padding: '6px 0',
                    borderBottom: i < 4 ? '1px solid var(--border-glass)' : 'none',
                  }}>
                    {fact}
                  </li>
                ))}
              </ul>
            </div>
          </div>
        </div>
      </main>
    </div>
  );
}
