import { useNavigate, useLocation } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import {
  LayoutDashboard, Upload, Shield, Eye,
  FileText, Users, AlertTriangle, LogOut,
  Activity, Lock, Key, QrCode
} from 'lucide-react';

/**
 * Sidebar — navigation component shared across all role dashboards.
 * Navigation items are filtered based on the user's role.
 */
export default function Sidebar() {
  const { user, logout } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();

  const patientNav = [
    { label: 'Dashboard', path: '/patient', icon: <LayoutDashboard size={18} /> },
    { label: 'My Records', path: '/patient/records', icon: <FileText size={18} /> },
    { label: 'Upload Record', path: '/patient/upload', icon: <Upload size={18} /> },
    { label: 'Manage Consents', path: '/patient/consents', icon: <Shield size={18} /> },
    { label: 'Emergency QR', path: '/patient/qr', icon: <QrCode size={18} /> },
  ];

  const doctorNav = [
    { label: 'Dashboard', path: '/doctor', icon: <LayoutDashboard size={18} /> },
    { label: 'View Records', path: '/doctor/records', icon: <Eye size={18} /> },
    { label: 'My Consents', path: '/doctor/consents', icon: <Key size={18} /> },
    { label: 'QR Scanner', path: '/doctor/qr-scanner', icon: <QrCode size={18} /> },
  ];

  const adminNav = [
    { label: 'Dashboard', path: '/admin', icon: <LayoutDashboard size={18} /> },
    { label: 'All Users', path: '/admin/users', icon: <Users size={18} /> },
    { label: 'Audit Log', path: '/admin/audit', icon: <Activity size={18} /> },
    { label: 'Break-Glass', path: '/admin/breakglass', icon: <AlertTriangle size={18} /> },
    { label: 'QR Scanner', path: '/admin/qr-scanner', icon: <QrCode size={18} /> },
  ];

  const navItems = user?.role === 'PATIENT' ? patientNav
    : user?.role === 'DOCTOR' ? doctorNav
    : adminNav;

  const roleColor = user?.role === 'PATIENT' ? 'patient'
    : user?.role === 'DOCTOR' ? 'doctor' : 'admin';

  const initials = user?.fullName?.split(' ').map(n => n[0]).join('').substring(0, 2).toUpperCase() || '?';

  const handleLogout = () => {
    logout();
    navigate('/login');
  };

  return (
    <aside className="sidebar">
      <div className="sidebar-logo">
        <div className="logo-icon">🔒</div>
        <div>
          <div className="logo-text">MediVault</div>
          <div className="logo-tagline">Medical Black Box</div>
        </div>
      </div>

      <div style={{ marginBottom: '8px' }}>
        <div className="nav-section-title">Navigation</div>
      </div>

      <nav>
        {navItems.map((item) => (
          <button
            key={item.path}
            className={`nav-item ${location.pathname === item.path ? 'active' : ''}`}
            onClick={() => navigate(item.path)}
          >
            <span className="nav-item-icon">{item.icon}</span>
            {item.label}
          </button>
        ))}
      </nav>

      <div className="sidebar-footer">
        <div className="user-card" style={{ marginBottom: '8px' }}>
          <div className={`user-avatar ${roleColor}`}>{initials}</div>
          <div style={{ flex: 1, minWidth: 0 }}>
            <div className="user-name truncate">{user?.fullName}</div>
            <div className="user-role">{user?.role?.replace('_', ' ')}</div>
          </div>
        </div>
        <button className="btn btn-ghost btn-full btn-sm" onClick={handleLogout}>
          <LogOut size={14} />
          Sign Out
        </button>
      </div>
    </aside>
  );
}
