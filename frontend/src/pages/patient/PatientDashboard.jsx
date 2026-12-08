import { useState, useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import { FileText, Shield, Upload, Plus, Clock, CheckCircle, QrCode } from 'lucide-react';
import toast from 'react-hot-toast';
import { useAuth } from '../../context/AuthContext';
import axiosInstance from '../../api/axiosInstance';
import Sidebar from '../../components/Sidebar';

export default function PatientDashboard() {
  const { user } = useAuth();
  const navigate = useNavigate();
  const [records, setRecords] = useState([]);
  const [consents, setConsents] = useState([]);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    const fetchData = async () => {
      try {
        const [recordsRes, consentsRes] = await Promise.all([
          axiosInstance.get('/api/patient/records'),
          axiosInstance.get('/api/consent/mine'),
        ]);
        setRecords(recordsRes.data);
        setConsents(consentsRes.data);
      } catch (err) {
        toast.error('Failed to load dashboard data');
      } finally {
        setLoading(false);
      }
    };
    fetchData();
  }, []);

  const activeConsents = consents.filter(c => c.isActive);
  const categoryCount = [...new Set(records.map(r => r.category))].length;

  const categoryColors = {
    LAB_REPORT: 'blue', PRESCRIPTION: 'green', RADIOLOGY: 'purple',
    SURGICAL_NOTES: 'red', VACCINATION: 'teal', GENERAL_CHECKUP: 'green',
    MENTAL_HEALTH: 'amber', DENTAL: 'blue'
  };

  return (
    <div className="app-layout">
      <Sidebar />
      <main className="main-content">
        <div className="page-header animate-fade-in">
          <h1 className="page-title">Patient Dashboard</h1>
          <p className="page-subtitle">Welcome back, {user?.fullName} — your records are encrypted and secure</p>
        </div>

        {/* Stats */}
        <div className="card-grid card-grid-3 mb-lg stagger-children">
          <div className="stat-card">
            <div className="stat-icon blue"><FileText size={24} /></div>
            <div>
              <div className="stat-value">{records.length}</div>
              <div className="stat-label">Total Records</div>
            </div>
          </div>
          <div className="stat-card">
            <div className="stat-icon green"><Shield size={24} /></div>
            <div>
              <div className="stat-value">{activeConsents.length}</div>
              <div className="stat-label">Active Consents</div>
            </div>
          </div>
          <div className="stat-card">
            <div className="stat-icon purple"><CheckCircle size={24} /></div>
            <div>
              <div className="stat-value">{categoryCount}</div>
              <div className="stat-label">Categories</div>
            </div>
          </div>
        </div>

        <div className="card-grid card-grid-2">
          {/* Quick Actions */}
          <div className="card animate-fade-in">
            <h3 style={{ marginBottom: '16px', display: 'flex', alignItems: 'center', gap: '8px' }}>
              <Upload size={20} style={{ color: 'var(--accent-primary)' }} />
              Quick Actions
            </h3>
            <div style={{ display: 'flex', flexDirection: 'column', gap: '10px' }}>
              <button className="btn btn-primary btn-full" onClick={() => navigate('/patient/upload')}>
                <Plus size={16} /> Upload New Record
              </button>
              <button className="btn btn-ghost btn-full" onClick={() => navigate('/patient/consents')}>
                <Shield size={16} /> Manage Doctor Access
              </button>
              <button className="btn btn-ghost btn-full" onClick={() => navigate('/patient/records')}>
                <FileText size={16} /> View All Records
              </button>
              <button
                className="btn btn-full"
                style={{
                  background: 'linear-gradient(135deg, rgba(252,129,129,0.15) 0%, rgba(246,173,85,0.15) 100%)',
                  border: '1px solid rgba(252,129,129,0.4)',
                  color: '#fc8181',
                }}
                onClick={() => navigate('/patient/qr')}
              >
                <QrCode size={16} /> 🚨 Emergency QR Code
              </button>
            </div>
          </div>

          {/* Recent Records */}
          <div className="card animate-fade-in">
            <h3 style={{ marginBottom: '16px', display: 'flex', alignItems: 'center', gap: '8px' }}>
              <FileText size={20} style={{ color: 'var(--accent-primary)' }} />
              Recent Records
            </h3>
            {loading ? (
              <div className="loading-overlay"><div className="spinner" /><span>Loading...</span></div>
            ) : records.length === 0 ? (
              <div className="empty-state">
                <div className="empty-state-icon">📄</div>
                <div className="empty-state-title">No records yet</div>
                <div className="empty-state-subtitle">Upload your first medical record to get started</div>
              </div>
            ) : (
              <div style={{ display: 'flex', flexDirection: 'column', gap: '10px' }}>
                {records.slice(0, 4).map(r => (
                  <div key={r.id} className="record-card">
                    <div className="record-card-header">
                      <span className="record-title">{r.title}</span>
                      <span className={`badge badge-${categoryColors[r.category] || 'blue'}`}>
                        {r.category.replace('_', ' ')}
                      </span>
                    </div>
                    <div className="record-meta">
                      <Clock size={12} />
                      {new Date(r.uploadTimestamp).toLocaleDateString()}
                    </div>
                  </div>
                ))}
              </div>
            )}
          </div>
        </div>

        {/* Active Consents */}
        {activeConsents.length > 0 && (
          <div className="card animate-fade-in mt-lg">
            <h3 style={{ marginBottom: '16px', display: 'flex', alignItems: 'center', gap: '8px' }}>
              <Shield size={20} style={{ color: 'var(--accent-secondary)' }} />
              Active Doctor Access
            </h3>
            <div style={{ display: 'flex', flexDirection: 'column', gap: '10px' }}>
              {activeConsents.slice(0, 5).map(c => (
                <div key={c.id} className="consent-card active">
                  <div>
                    <div style={{ fontWeight: 600, color: 'var(--text-primary)' }}>Dr. {c.doctorName}</div>
                    <div style={{ fontSize: '0.8rem', color: 'var(--text-muted)' }}>{c.doctorSpecialty}</div>
                  </div>
                  <span className={`badge badge-blue`}>{c.category.replace('_', ' ')}</span>
                  <div style={{ textAlign: 'right', fontSize: '0.75rem', color: 'var(--text-muted)' }}>
                    <div>Until</div>
                    <div style={{ color: 'var(--accent-warning)' }}>
                      {new Date(c.validUntil).toLocaleDateString()}
                    </div>
                  </div>
                </div>
              ))}
            </div>
          </div>
        )}
      </main>
    </div>
  );
}
