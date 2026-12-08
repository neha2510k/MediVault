import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { Eye, EyeOff, Lock, User } from 'lucide-react';
import toast from 'react-hot-toast';
import { useAuth } from '../context/AuthContext';
import axiosInstance from '../api/axiosInstance';

export default function LoginPage() {
  const [form, setForm] = useState({ username: '', password: '' });
  const [showPassword, setShowPassword] = useState(false);
  const [loading, setLoading] = useState(false);
  const { login } = useAuth();
  const navigate = useNavigate();

  const handleSubmit = async (e) => {
    e.preventDefault();
    setLoading(true);
    try {
      const res = await axiosInstance.post('/api/auth/login', form);
      login(res.data);
      toast.success(`Welcome back, ${res.data.fullName}!`);
      // Redirect based on role
      const role = res.data.role;
      if (role === 'PATIENT') navigate('/patient');
      else if (role === 'DOCTOR') navigate('/doctor');
      else if (role === 'HOSPITAL_ADMIN') navigate('/admin');
    } catch (err) {
      const msg = err.response?.data?.message || 'Login failed. Check your credentials.';
      toast.error(msg);
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="auth-page">
      <div className="auth-card animate-scale-in">
        <div className="auth-logo">
          <div className="auth-logo-icon">🔒</div>
          <h1 className="auth-title">MediVault</h1>
          <p className="auth-subtitle">AI-Powered Medical Black Box</p>
        </div>

        <h2 style={{ marginBottom: '24px', fontSize: '1.3rem' }}>Sign in to your account</h2>

        <form onSubmit={handleSubmit}>
          <div className="form-group">
            <label className="form-label">Username</label>
            <div style={{ position: 'relative' }}>
              <input
                id="login-username"
                className="form-input"
                style={{ paddingLeft: '40px' }}
                placeholder="Enter your username"
                value={form.username}
                onChange={e => setForm({ ...form, username: e.target.value })}
                required
                autoComplete="username"
              />
              <User size={16} style={{ position: 'absolute', left: '14px', top: '50%', transform: 'translateY(-50%)', color: 'var(--text-muted)' }} />
            </div>
          </div>

          <div className="form-group">
            <label className="form-label">Password</label>
            <div style={{ position: 'relative' }}>
              <input
                id="login-password"
                className="form-input"
                style={{ paddingLeft: '40px', paddingRight: '44px' }}
                type={showPassword ? 'text' : 'password'}
                placeholder="Enter your password"
                value={form.password}
                onChange={e => setForm({ ...form, password: e.target.value })}
                required
                autoComplete="current-password"
              />
              <Lock size={16} style={{ position: 'absolute', left: '14px', top: '50%', transform: 'translateY(-50%)', color: 'var(--text-muted)' }} />
              <button
                type="button"
                style={{ position: 'absolute', right: '12px', top: '50%', transform: 'translateY(-50%)', background: 'none', border: 'none', cursor: 'pointer', color: 'var(--text-muted)' }}
                onClick={() => setShowPassword(!showPassword)}
              >
                {showPassword ? <EyeOff size={16} /> : <Eye size={16} />}
              </button>
            </div>
          </div>

          <button id="login-submit" type="submit" className="btn btn-primary btn-full btn-lg" disabled={loading} style={{ marginTop: '8px' }}>
            {loading ? <><span className="spinner" /> Signing in...</> : '→ Sign In'}
          </button>
        </form>

        <div className="divider" />
        <p className="text-center text-sm" style={{ color: 'var(--text-muted)' }}>
          Don't have an account?{' '}
          <Link to="/register" style={{ color: 'var(--accent-primary)', fontWeight: 600 }}>Register here</Link>
        </p>

        {/* Demo credentials hint */}
        <div className="alert alert-info mt-md" style={{ fontSize: '0.75rem' }}>
          <span>💡</span>
          <div style={{ width: '100%' }}>
            <strong>Demo Credentials</strong>
            <table style={{ width: '100%', marginTop: '6px', borderCollapse: 'collapse', fontSize: '0.7rem' }}>
              <thead>
                <tr style={{ color: 'var(--text-muted)' }}>
                  <th style={{ textAlign: 'left', paddingBottom: '4px' }}>Role</th>
                  <th style={{ textAlign: 'left', paddingBottom: '4px' }}>Username</th>
                  <th style={{ textAlign: 'left', paddingBottom: '4px' }}>Password</th>
                </tr>
              </thead>
              <tbody>
                <tr><td>Doctor</td><td><code>neha1234</code></td><td><code>Neha@2505</code></td></tr>
                <tr><td>Doctor</td><td><code>testdoctor</code></td><td><code>Test@123</code></td></tr>
                <tr><td>Patient</td><td><code>alice12345</code></td><td><code>Neha@2505</code></td></tr>
                <tr><td>Admin</td><td>Register a new account</td><td>—</td></tr>
              </tbody>
            </table>
          </div>
        </div>
      </div>
    </div>
  );
}
