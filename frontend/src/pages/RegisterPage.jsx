import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { User, Mail, Lock, Stethoscope } from 'lucide-react';
import toast from 'react-hot-toast';
import { useAuth } from '../context/AuthContext';
import axiosInstance from '../api/axiosInstance';

const ROLES = [
  { value: 'PATIENT', label: '🧑‍⚕️ Patient', desc: 'Upload and manage your own medical records' },
  { value: 'DOCTOR', label: '👨‍⚕️ Doctor', desc: 'Access patient records with consent' },
  { value: 'HOSPITAL_ADMIN', label: '🏥 Hospital Admin', desc: 'Manage platform and audit logs' },
];

export default function RegisterPage() {
  const [form, setForm] = useState({
    username: '', password: '', email: '', fullName: '',
    role: 'PATIENT', specialty: ''
  });
  const [loading, setLoading] = useState(false);
  const { login } = useAuth();
  const navigate = useNavigate();

  const handleSubmit = async (e) => {
    e.preventDefault();
    setLoading(true);
    try {
      const payload = { ...form };
      if (form.role !== 'DOCTOR') delete payload.specialty;
      const res = await axiosInstance.post('/api/auth/register', payload);
      login(res.data);
      toast.success(`Account created! Welcome, ${res.data.fullName}!`);
      const role = res.data.role;
      if (role === 'PATIENT') navigate('/patient');
      else if (role === 'DOCTOR') navigate('/doctor');
      else navigate('/admin');
    } catch (err) {
      const msg = err.response?.data?.message
        || Object.values(err.response?.data?.fieldErrors || {}).join(', ')
        || 'Registration failed.';
      toast.error(msg);
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="auth-page">
      <div className="auth-card animate-scale-in" style={{ maxWidth: '520px' }}>
        <div className="auth-logo">
          <div className="auth-logo-icon">🔒</div>
          <h1 className="auth-title">MediVault</h1>
          <p className="auth-subtitle">Create your secure account</p>
        </div>

        <form onSubmit={handleSubmit}>
          {/* Role Selector */}
          <div className="form-group">
            <label className="form-label">Account Type</label>
            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3, 1fr)', gap: '8px' }}>
              {ROLES.map(r => (
                <button
                  key={r.value}
                  type="button"
                  onClick={() => setForm({ ...form, role: r.value })}
                  style={{
                    padding: '10px 8px',
                    borderRadius: '10px',
                    border: form.role === r.value
                      ? '2px solid var(--accent-primary)'
                      : '1px solid var(--border-glass)',
                    background: form.role === r.value
                      ? 'rgba(99,179,237,0.1)' : 'rgba(255,255,255,0.03)',
                    cursor: 'pointer',
                    color: form.role === r.value ? 'var(--accent-primary)' : 'var(--text-secondary)',
                    fontSize: '0.75rem',
                    fontWeight: 600,
                    textAlign: 'center',
                    transition: 'all 0.2s',
                    fontFamily: 'Inter, sans-serif',
                  }}
                >
                  {r.label}
                </button>
              ))}
            </div>
          </div>

          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '12px' }}>
            <div className="form-group" style={{ marginBottom: 0 }}>
              <label className="form-label">Full Name</label>
              <input id="reg-fullname" className="form-input" placeholder="Dr. Jane Smith"
                value={form.fullName} onChange={e => setForm({ ...form, fullName: e.target.value })} required />
            </div>
            <div className="form-group" style={{ marginBottom: 0 }}>
              <label className="form-label">Username</label>
              <input id="reg-username" className="form-input" placeholder="janesmith"
                value={form.username} onChange={e => setForm({ ...form, username: e.target.value })} required />
            </div>
          </div>

          <div className="form-group mt-md">
            <label className="form-label">Email</label>
            <input id="reg-email" className="form-input" type="email" placeholder="jane@hospital.com"
              value={form.email} onChange={e => setForm({ ...form, email: e.target.value })} />
          </div>

          <div className="form-group">
            <label className="form-label">Password</label>
            <input id="reg-password" className="form-input" type="password" placeholder="Min. 6 characters"
              value={form.password} onChange={e => setForm({ ...form, password: e.target.value })} required minLength={6} />
          </div>

          {form.role === 'DOCTOR' && (
            <div className="form-group animate-fade-in">
              <label className="form-label">Medical Specialty</label>
              <input id="reg-specialty" className="form-input" placeholder="e.g., Cardiology, Orthopedics"
                value={form.specialty} onChange={e => setForm({ ...form, specialty: e.target.value })} />
            </div>
          )}

          <button id="reg-submit" type="submit" className="btn btn-primary btn-full btn-lg" disabled={loading} style={{ marginTop: '8px' }}>
            {loading ? <><span className="spinner" /> Creating account...</> : '✓ Create Account'}
          </button>
        </form>

        <div className="divider" />
        <p className="text-center text-sm" style={{ color: 'var(--text-muted)' }}>
          Already have an account?{' '}
          <Link to="/login" style={{ color: 'var(--accent-primary)', fontWeight: 600 }}>Sign in</Link>
        </p>
      </div>
    </div>
  );
}
