import { useState, useEffect } from 'react';
import { Shield, Plus, Trash2, Clock, CheckCircle, XCircle } from 'lucide-react';
import toast from 'react-hot-toast';
import axiosInstance from '../../api/axiosInstance';
import Sidebar from '../../components/Sidebar';

const CATEGORIES = [
  'LAB_REPORT', 'PRESCRIPTION', 'RADIOLOGY', 'SURGICAL_NOTES',
  'VACCINATION', 'GENERAL_CHECKUP', 'MENTAL_HEALTH', 'DENTAL'
];

const defaultForm = {
  doctorId: '',
  recordCategory: 'LAB_REPORT',
  validFrom: new Date().toISOString().slice(0, 16),
  validUntil: new Date(Date.now() + 7 * 24 * 60 * 60 * 1000).toISOString().slice(0, 16),
};

export default function ManageConsents() {
  const [consents, setConsents] = useState([]);
  const [doctors, setDoctors] = useState([]);
  const [form, setForm] = useState(defaultForm);
  const [showModal, setShowModal] = useState(false);
  const [loading, setLoading] = useState(true);

  const fetchData = async () => {
    try {
      const [consentRes, docRes] = await Promise.all([
        axiosInstance.get('/api/consent/mine'),
        axiosInstance.get('/api/consent/doctors'),
      ]);
      setConsents(consentRes.data);
      setDoctors(docRes.data);
    } catch (err) {
      toast.error('Failed to load consents');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => { fetchData(); }, []);

  const handleGrant = async (e) => {
    e.preventDefault();
    try {
      await axiosInstance.post('/api/consent/grant', {
        doctorId: parseInt(form.doctorId),
        recordCategory: form.recordCategory,
        validFrom: form.validFrom + ':00',
        validUntil: form.validUntil + ':00',
      });
      toast.success('Consent granted successfully!');
      setShowModal(false);
      setForm(defaultForm);
      fetchData();
    } catch (err) {
      toast.error(err.response?.data?.message || 'Failed to grant consent');
    }
  };

  const handleRevoke = async (consentId) => {
    if (!confirm('Are you sure you want to revoke this consent?')) return;
    try {
      await axiosInstance.delete(`/api/consent/${consentId}`);
      toast.success('Consent revoked');
      fetchData();
    } catch (err) {
      toast.error('Failed to revoke consent');
    }
  };

  const activeConsents = consents.filter(c => c.isActive);
  const inactiveConsents = consents.filter(c => !c.isActive);

  return (
    <div className="app-layout">
      <Sidebar />
      <main className="main-content">
        <div className="page-header flex justify-between items-center animate-fade-in">
          <div>
            <h1 className="page-title">Manage Consents</h1>
            <p className="page-subtitle">Control exactly which doctors can access which of your records, and for how long</p>
          </div>
          <button className="btn btn-primary" onClick={() => setShowModal(true)}>
            <Plus size={16} /> Grant Consent
          </button>
        </div>

        {/* Active Consents */}
        <div className="card animate-fade-in mb-lg">
          <h3 style={{ marginBottom: '16px', color: 'var(--accent-secondary)' }}>
            ✅ Active Consents ({activeConsents.length})
          </h3>
          {loading ? (
            <div className="loading-overlay"><div className="spinner" /></div>
          ) : activeConsents.length === 0 ? (
            <div className="empty-state">
              <div className="empty-state-icon">🔒</div>
              <div className="empty-state-title">No active consents</div>
              <div className="empty-state-subtitle">No doctors currently have access to your records</div>
            </div>
          ) : (
            <div style={{ display: 'flex', flexDirection: 'column', gap: '10px' }}>
              {activeConsents.map(c => (
                <div key={c.id} className="consent-card active">
                  <div style={{ flex: 1 }}>
                    <div style={{ fontWeight: 600 }}>Dr. {c.doctorName}</div>
                    <div style={{ fontSize: '0.8rem', color: 'var(--text-muted)' }}>{c.doctorSpecialty || 'General'}</div>
                  </div>
                  <span className="badge badge-blue">{c.category.replace('_', ' ')}</span>
                  <div style={{ textAlign: 'right', fontSize: '0.75rem', color: 'var(--text-muted)' }}>
                    <div>Expires</div>
                    <div style={{ color: 'var(--accent-warning)', fontWeight: 600 }}>
                      {new Date(c.validUntil).toLocaleDateString()}
                    </div>
                  </div>
                  <button
                    className="btn btn-danger btn-sm"
                    onClick={() => handleRevoke(c.id)}
                    title="Revoke consent"
                  >
                    <Trash2 size={14} /> Revoke
                  </button>
                </div>
              ))}
            </div>
          )}
        </div>

        {/* Historical Consents */}
        {inactiveConsents.length > 0 && (
          <div className="card animate-fade-in">
            <h3 style={{ marginBottom: '16px', color: 'var(--text-muted)' }}>
              History ({inactiveConsents.length})
            </h3>
            <div style={{ display: 'flex', flexDirection: 'column', gap: '10px' }}>
              {inactiveConsents.map(c => (
                <div key={c.id} className="consent-card inactive">
                  <XCircle size={16} style={{ color: 'var(--accent-danger)', flexShrink: 0 }} />
                  <div style={{ flex: 1 }}>
                    <div style={{ fontWeight: 600, fontSize: '0.9rem' }}>Dr. {c.doctorName}</div>
                    <div style={{ fontSize: '0.75rem', color: 'var(--text-muted)' }}>
                      {c.revokedAt ? `Revoked: ${new Date(c.revokedAt).toLocaleDateString()}` : `Expired: ${new Date(c.validUntil).toLocaleDateString()}`}
                    </div>
                  </div>
                  <span className="badge badge-red">{c.category.replace('_', ' ')}</span>
                </div>
              ))}
            </div>
          </div>
        )}

        {/* Grant Consent Modal */}
        {showModal && (
          <div className="modal-overlay" onClick={() => setShowModal(false)}>
            <div className="modal" onClick={e => e.stopPropagation()}>
              <div className="modal-header">
                <h3 className="modal-title">Grant Doctor Access</h3>
                <button className="modal-close" onClick={() => setShowModal(false)}>×</button>
              </div>
              <form onSubmit={handleGrant}>
                <div className="form-group">
                  <label className="form-label">Select Doctor *</label>
                  <select
                    className="form-select"
                    value={form.doctorId}
                    onChange={e => setForm({ ...form, doctorId: e.target.value })}
                    required
                  >
                    <option value="">-- Choose a doctor --</option>
                    {doctors.map(d => (
                      <option key={d.id} value={d.id}>
                        Dr. {d.fullName} ({d.specialty || 'General'})
                      </option>
                    ))}
                  </select>
                </div>
                <div className="form-group">
                  <label className="form-label">Record Category *</label>
                  <select
                    className="form-select"
                    value={form.recordCategory}
                    onChange={e => setForm({ ...form, recordCategory: e.target.value })}
                  >
                    {CATEGORIES.map(cat => (
                      <option key={cat} value={cat}>{cat.replace(/_/g, ' ')}</option>
                    ))}
                  </select>
                  <span className="text-xs" style={{ color: 'var(--text-muted)', marginTop: '4px' }}>
                    The doctor will ONLY see records in this category
                  </span>
                </div>
                <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '12px' }}>
                  <div className="form-group" style={{ marginBottom: 0 }}>
                    <label className="form-label">Valid From *</label>
                    <input
                      className="form-input"
                      type="datetime-local"
                      value={form.validFrom}
                      onChange={e => setForm({ ...form, validFrom: e.target.value })}
                      required
                    />
                  </div>
                  <div className="form-group" style={{ marginBottom: 0 }}>
                    <label className="form-label">Valid Until *</label>
                    <input
                      className="form-input"
                      type="datetime-local"
                      value={form.validUntil}
                      onChange={e => setForm({ ...form, validUntil: e.target.value })}
                      required
                    />
                  </div>
                </div>
                <div className="alert alert-warning mt-md" style={{ fontSize: '0.8rem' }}>
                  ⚠️ The doctor will be able to view ALL your {form.recordCategory.replace(/_/g, ' ')} records until the expiry date.
                </div>
                <button type="submit" className="btn btn-success btn-full btn-lg" style={{ marginTop: '16px' }}>
                  <Shield size={16} /> Grant Access
                </button>
              </form>
            </div>
          </div>
        )}
      </main>
    </div>
  );
}
