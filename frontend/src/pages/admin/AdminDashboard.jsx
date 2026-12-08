import { useState, useEffect, useCallback } from 'react';
import {
  Users, Activity, AlertTriangle, Shield, CheckCircle, XCircle,
  Brain, Zap, TrendingUp, RefreshCw, Info, ChevronDown, ChevronUp,
  AlertCircle, BarChart2
} from 'lucide-react';
import toast from 'react-hot-toast';
import axiosInstance from '../../api/axiosInstance';
import Sidebar from '../../components/Sidebar';

export default function AdminDashboard() {
  const [users, setUsers] = useState([]);
  const [auditLog, setAuditLog] = useState([]);
  const [auditMeta, setAuditMeta] = useState({ totalEntries: 0, totalPages: 0, currentPage: 0 });
  const [breakGlassRequests, setBreakGlassRequests] = useState([]);
  const [pendingRequests, setPendingRequests] = useState([]);
  const [chainValid, setChainValid] = useState(null);
  const [loading, setLoading] = useState(true);
  const [activeTab, setActiveTab] = useState('overview');
  const [auditPage, setAuditPage] = useState(0);

  // Break-glass form
  const [bgForm, setBgForm] = useState({ patientId: '', reason: '' });
  const [patients, setPatients] = useState([]);

  // AI Anomaly Detection state
  const [anomalyResult, setAnomalyResult] = useState(null);
  const [modelInfo, setModelInfo] = useState(null);
  const [detectingAnomalies, setDetectingAnomalies] = useState(false);
  const [showModelInfo, setShowModelInfo] = useState(false);

  const fetchData = useCallback(async () => {
    try {
      const [usersRes, auditRes, pendingRes, allBgRes] = await Promise.all([
        axiosInstance.get('/api/admin/users'),
        axiosInstance.get(`/api/audit/logs?page=${auditPage}&size=15`),
        axiosInstance.get('/api/admin/break-glass/pending'),
        axiosInstance.get('/api/admin/break-glass/all'),
      ]);
      setUsers(usersRes.data);
      setAuditLog(auditRes.data.entries);
      setAuditMeta({
        totalEntries: auditRes.data.totalEntries,
        totalPages: auditRes.data.totalPages,
        currentPage: auditRes.data.currentPage,
      });
      setPendingRequests(pendingRes.data);
      setBreakGlassRequests(allBgRes.data);
      setPatients(usersRes.data.filter(u => u.role === 'PATIENT'));
    } catch {
      toast.error('Failed to load admin data');
    } finally {
      setLoading(false);
    }
  }, [auditPage]);

  useEffect(() => { fetchData(); }, [fetchData]);

  // Load model info once on mount
  useEffect(() => {
    axiosInstance.get('/api/ai/anomalies/model-info')
      .then(res => setModelInfo(res.data))
      .catch(() => {}); // silent — AI service might not be up
  }, []);

  const verifyChain = async () => {
    try {
      const res = await axiosInstance.get('/api/audit/verify');
      setChainValid(res.data);
      if (res.data.valid) toast.success('Hash chain integrity verified! ✓');
      else toast.error('⚠️ Chain integrity FAILED — tampering detected!');
    } catch {
      toast.error('Verification failed');
    }
  };

  const handleBreakGlassRequest = async (e) => {
    e.preventDefault();
    try {
      const res = await axiosInstance.post('/api/admin/break-glass/request', bgForm);
      toast.success(`Break-glass request submitted (ID: ${res.data.requestId}). Awaiting second admin approval.`);
      setBgForm({ patientId: '', reason: '' });
      fetchData();
    } catch (err) {
      toast.error(err.response?.data?.message || 'Failed to submit request');
    }
  };

  const handleApprove = async (requestId) => {
    try {
      await axiosInstance.post(`/api/admin/break-glass/${requestId}/approve`);
      toast.success('Break-glass request APPROVED — 1 hour access window granted');
      fetchData();
    } catch (err) {
      toast.error(err.response?.data?.message || 'Failed to approve');
    }
  };

  const handleDeny = async (requestId) => {
    try {
      await axiosInstance.post(`/api/admin/break-glass/${requestId}/deny`);
      toast.success('Break-glass request denied');
      fetchData();
    } catch (err) {
      toast.error(err.response?.data?.message || 'Failed to deny');
    }
  };

  /** Call GET /api/ai/anomalies to run Isolation Forest on recent audit events */
  const handleDetectAnomalies = async () => {
    setDetectingAnomalies(true);
    setAnomalyResult(null);
    try {
      const res = await axiosInstance.get('/api/ai/anomalies?limit=200');
      setAnomalyResult(res.data);
      if (res.data.anomalies_detected) {
        toast.error(`⚠️ ${res.data.flags?.length || 0} anomaly/anomalies detected! Risk score: ${res.data.risk_score}/100`);
      } else {
        toast.success('✓ No anomalies detected — access patterns look normal');
      }
      // Update model info from the response
      if (res.data.model_info) setModelInfo(res.data.model_info);
    } catch (err) {
      toast.error(err.response?.data?.details || 'Anomaly detection failed — is the AI service running?');
    } finally {
      setDetectingAnomalies(false);
    }
  };

  const severityColor = (sev) => {
    if (sev === 'CRITICAL') return '#fc8181';
    if (sev === 'HIGH')     return '#f6ad55';
    if (sev === 'MEDIUM')   return '#fbd38d';
    return '#68d391';
  };

  const patientCount = users.filter(u => u.role === 'PATIENT').length;
  const doctorCount  = users.filter(u => u.role === 'DOCTOR').length;

  return (
    <div className="app-layout">
      <Sidebar />
      <main className="main-content">
        <div className="page-header animate-fade-in">
          <h1 className="page-title" style={{ backgroundImage: 'var(--gradient-admin)', WebkitBackgroundClip: 'text', backgroundClip: 'text', WebkitTextFillColor: 'transparent' }}>
            Admin Dashboard
          </h1>
          <p className="page-subtitle">System overview, audit log integrity, and emergency access management</p>
        </div>

        {/* Tab Navigation */}
        <div className="flex gap-sm mb-lg animate-fade-in" style={{ borderBottom: '1px solid var(--border-glass)', paddingBottom: '12px' }}>
          {[
            { id: 'overview',   label: 'Overview',   icon: <Shield size={16} /> },
            { id: 'users',      label: 'Users',      icon: <Users size={16} /> },
            { id: 'audit',      label: 'Audit Log',  icon: <Activity size={16} /> },
            { id: 'breakglass', label: `Break-Glass ${pendingRequests.length > 0 ? `(${pendingRequests.length})` : ''}`, icon: <AlertTriangle size={16} /> },
            { id: 'anomaly',    label: 'AI Anomalies', icon: <Brain size={16} /> },
          ].map(tab => (
            <button
              key={tab.id}
              className={`btn btn-sm ${activeTab === tab.id ? 'btn-admin' : 'btn-ghost'}`}
              onClick={() => setActiveTab(tab.id)}
            >
              {tab.icon} {tab.label}
            </button>
          ))}
        </div>

        {/* ════════════════ OVERVIEW TAB ════════════════ */}
        {activeTab === 'overview' && (
          <div className="stagger-children">
            <div className="card-grid card-grid-3 mb-lg">
              <div className="stat-card">
                <div className="stat-icon blue"><Users size={24} /></div>
                <div><div className="stat-value">{users.length}</div><div className="stat-label">Total Users</div></div>
              </div>
              <div className="stat-card">
                <div className="stat-icon green"><Activity size={24} /></div>
                <div><div className="stat-value">{auditMeta.totalEntries}</div><div className="stat-label">Audit Events</div></div>
              </div>
              <div className="stat-card">
                <div className="stat-icon red"><AlertTriangle size={24} /></div>
                <div><div className="stat-value">{pendingRequests.length}</div><div className="stat-label">Pending Break-Glass</div></div>
              </div>
            </div>

            {/* Chain Integrity */}
            <div className="card">
              <h3 style={{ marginBottom: '16px' }}>🔗 Audit Log Integrity</h3>
              <p style={{ color: 'var(--text-secondary)', fontSize: '0.875rem', marginBottom: '16px' }}>
                Verify the SHA-256 hash chain to detect any tampering with the audit log. Each log entry&apos;s hash links to the previous entry — any modification breaks the chain.
              </p>
              <button className="btn btn-admin" onClick={verifyChain}>
                <Shield size={16} /> Verify Hash Chain Integrity
              </button>
              {chainValid && (
                <div className={`alert ${chainValid.valid ? 'alert-success' : 'alert-danger'} mt-md animate-fade-in`}>
                  {chainValid.valid ? <CheckCircle size={16} /> : <XCircle size={16} />}
                  <div>
                    <strong>{chainValid.valid ? '✓ Chain Intact' : '⚠️ Tampering Detected!'}</strong>
                    <div style={{ fontSize: '0.8rem', marginTop: '4px' }}>{chainValid.message}</div>
                  </div>
                </div>
              )}
            </div>

            {/* Quick Anomaly Status on Overview */}
            {modelInfo && (
              <div className="card" style={{ borderLeft: '3px solid rgba(168,85,247,0.5)' }}>
                <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: '12px' }}>
                  <h3 style={{ display: 'flex', alignItems: 'center', gap: '8px', margin: 0 }}>
                    <Brain size={20} style={{ color: '#a855f7' }} /> AI Anomaly Model Status
                  </h3>
                  <button className="btn btn-sm" onClick={() => setActiveTab('anomaly')}
                    style={{ background: 'linear-gradient(135deg,#7c3aed,#a855f7)', color: '#fff', border: 'none' }}>
                    Run Detection →
                  </button>
                </div>
                <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3,1fr)', gap: '12px' }}>
                  {[
                    { label: 'Algorithm', value: 'Isolation Forest' },
                    { label: 'Precision',  value: `${(modelInfo.eval_precision * 100).toFixed(1)}%` },
                    { label: 'Recall',     value: `${(modelInfo.eval_recall * 100).toFixed(1)}%` },
                  ].map(({ label, value }) => (
                    <div key={label} style={{ background: 'rgba(168,85,247,0.08)', borderRadius: '10px', padding: '12px', textAlign: 'center', border: '1px solid rgba(168,85,247,0.2)' }}>
                      <div style={{ fontSize: '0.7rem', color: 'var(--text-muted)', marginBottom: '4px' }}>{label}</div>
                      <div style={{ fontWeight: 700, color: '#a855f7', fontSize: '1rem' }}>{value}</div>
                    </div>
                  ))}
                </div>
              </div>
            )}
          </div>
        )}

        {/* ════════════════ USERS TAB ════════════════ */}
        {activeTab === 'users' && (
          <div className="card animate-fade-in">
            <h3 style={{ marginBottom: '16px' }}>All Users ({users.length})</h3>
            <div style={{ display: 'flex', gap: '12px', marginBottom: '16px' }}>
              {[
                { label: 'Patients', count: patientCount, color: 'badge-blue' },
                { label: 'Doctors', count: doctorCount, color: 'badge-green' },
                { label: 'Admins', count: users.filter(u => u.role === 'HOSPITAL_ADMIN').length, color: 'badge-purple' },
              ].map(({ label, count, color }) => (
                <span key={label} className={`badge ${color}`}>{label}: {count}</span>
              ))}
            </div>
            <div className="table-container">
              <table>
                <thead>
                  <tr>
                    <th>ID</th><th>Full Name</th><th>Username</th><th>Role</th>
                    <th>Specialty</th><th>Registered</th>
                  </tr>
                </thead>
                <tbody>
                  {users.map(u => (
                    <tr key={u.id}>
                      <td><code>{u.id}</code></td>
                      <td style={{ fontWeight: 600, color: 'var(--text-primary)' }}>{u.fullName}</td>
                      <td>{u.username}</td>
                      <td>
                        <span className={`badge ${u.role === 'PATIENT' ? 'badge-blue' : u.role === 'DOCTOR' ? 'badge-green' : 'badge-purple'}`}>
                          {u.role.replace('_', ' ')}
                        </span>
                      </td>
                      <td>{u.specialty || '—'}</td>
                      <td style={{ fontSize: '0.8rem' }}>{new Date(u.createdAt).toLocaleDateString()}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        )}

        {/* ════════════════ AUDIT LOG TAB ════════════════ */}
        {activeTab === 'audit' && (
          <div className="card animate-fade-in">
            <div className="flex justify-between items-center mb-lg">
              <h3>Audit Log ({auditMeta.totalEntries} total entries)</h3>
              <button className="btn btn-admin btn-sm" onClick={verifyChain}>
                <Shield size={14} /> Verify Chain
              </button>
            </div>
            {chainValid && (
              <div className={`alert ${chainValid.valid ? 'alert-success' : 'alert-danger'} mb-md`} style={{ fontSize: '0.8rem' }}>
                {chainValid.valid ? '✓ Chain intact' : '⚠️ ' + chainValid.message}
              </div>
            )}
            <div className="table-container">
              <table>
                <thead>
                  <tr>
                    <th>ID</th><th>Timestamp</th><th>Actor</th><th>Action</th>
                    <th>Outcome</th><th>Target</th><th>Hash (Preview)</th>
                  </tr>
                </thead>
                <tbody>
                  {auditLog.map(entry => (
                    <tr key={entry.id} style={entry.isBreakGlass ? { background: 'rgba(252,129,129,0.06)' } : {}}>
                      <td><code style={{ fontSize: '0.7rem' }}>{entry.id}</code></td>
                      <td style={{ fontSize: '0.75rem' }}>{new Date(entry.timestamp).toLocaleString()}</td>
                      <td>
                        <div style={{ fontWeight: 600, fontSize: '0.85rem' }}>{entry.actorUsername}</div>
                        <div style={{ fontSize: '0.7rem', color: 'var(--text-muted)' }}>{entry.actorRole}</div>
                      </td>
                      <td>
                        <div className="flex items-center gap-sm">
                          {entry.isBreakGlass && <span style={{ color: 'var(--accent-danger)' }}>🚨</span>}
                          <span style={{ fontSize: '0.8rem' }}>{entry.actionType}</span>
                        </div>
                      </td>
                      <td>
                        <span className={`badge ${entry.outcome === 'SUCCESS' ? 'badge-green' : 'badge-red'}`}>
                          {entry.outcome}
                        </span>
                      </td>
                      <td style={{ fontSize: '0.8rem' }}>{entry.targetUser || entry.targetRecord || '—'}</td>
                      <td><span className="hash-display">{entry.entryHash}</span></td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            {/* Pagination */}
            <div className="flex justify-between items-center mt-md">
              <span style={{ fontSize: '0.8rem', color: 'var(--text-muted)' }}>
                Page {auditMeta.currentPage + 1} of {auditMeta.totalPages}
              </span>
              <div className="flex gap-sm">
                <button className="btn btn-ghost btn-sm" disabled={auditPage === 0}
                  onClick={() => setAuditPage(p => p - 1)}>← Previous</button>
                <button className="btn btn-ghost btn-sm" disabled={auditPage >= auditMeta.totalPages - 1}
                  onClick={() => setAuditPage(p => p + 1)}>Next →</button>
              </div>
            </div>
          </div>
        )}

        {/* ════════════════ BREAK-GLASS TAB ════════════════ */}
        {activeTab === 'breakglass' && (
          <div style={{ display: 'flex', flexDirection: 'column', gap: '24px' }}>
            {/* Request Form */}
            <div className="card animate-fade-in">
              <h3 style={{ marginBottom: '16px', color: 'var(--accent-danger)' }}>
                🚨 Request Emergency Access
              </h3>
              <div className="alert alert-warning mb-lg" style={{ fontSize: '0.8rem' }}>
                ⚠️ A DIFFERENT admin must approve this request. You cannot approve your own break-glass request. All emergency access is flagged in the audit log.
              </div>
              <form onSubmit={handleBreakGlassRequest}>
                <div className="form-group">
                  <label className="form-label">Select Patient *</label>
                  <select className="form-select" value={bgForm.patientId}
                    onChange={e => setBgForm({ ...bgForm, patientId: parseInt(e.target.value) })} required>
                    <option value="">-- Choose patient --</option>
                    {patients.map(p => (
                      <option key={p.id} value={p.id}>{p.fullName} ({p.username})</option>
                    ))}
                  </select>
                </div>
                <div className="form-group">
                  <label className="form-label">Clinical Justification *</label>
                  <textarea className="form-textarea" placeholder="e.g., Patient is unconscious in ICU and allergies are unknown. Need records for emergency treatment."
                    value={bgForm.reason} onChange={e => setBgForm({ ...bgForm, reason: e.target.value })} required />
                </div>
                <button type="submit" className="btn btn-danger btn-full">
                  <AlertTriangle size={16} /> Submit Break-Glass Request
                </button>
              </form>
            </div>

            {/* Pending Approvals */}
            {pendingRequests.length > 0 && (
              <div className="card animate-fade-in">
                <h3 style={{ marginBottom: '16px', color: 'var(--accent-warning)' }}>
                  ⏳ Pending Approvals ({pendingRequests.length})
                </h3>
                <div style={{ display: 'flex', flexDirection: 'column', gap: '12px' }}>
                  {pendingRequests.map(r => (
                    <div key={r.id} className="alert alert-break-glass animate-fade-in" style={{ display: 'block', padding: '16px' }}>
                      <div style={{ marginBottom: '8px' }}>
                        <strong>Request #{r.id}</strong> — Requested by: {r.requestingAdminName}
                      </div>
                      <div style={{ fontSize: '0.85rem', marginBottom: '4px' }}>
                        Patient: <strong>{r.patientName}</strong>
                      </div>
                      <div style={{ fontSize: '0.85rem', color: 'var(--text-secondary)', marginBottom: '12px' }}>
                        Reason: {r.reason}
                      </div>
                      <div className="flex gap-sm">
                        <button className="btn btn-success btn-sm" onClick={() => handleApprove(r.id)}>
                          <CheckCircle size={14} /> Approve
                        </button>
                        <button className="btn btn-danger btn-sm" onClick={() => handleDeny(r.id)}>
                          <XCircle size={14} /> Deny
                        </button>
                      </div>
                    </div>
                  ))}
                </div>
              </div>
            )}

            {/* All Requests History */}
            <div className="card animate-fade-in">
              <h3 style={{ marginBottom: '16px' }}>Break-Glass History</h3>
              {breakGlassRequests.length === 0 ? (
                <div className="empty-state">
                  <div className="empty-state-icon">🔒</div>
                  <div className="empty-state-title">No break-glass requests</div>
                </div>
              ) : (
                <div className="table-container">
                  <table>
                    <thead>
                      <tr>
                        <th>ID</th><th>Requesting Admin</th><th>Approving Admin</th>
                        <th>Patient</th><th>Status</th><th>Requested</th><th>Access Expires</th>
                      </tr>
                    </thead>
                    <tbody>
                      {breakGlassRequests.map(r => (
                        <tr key={r.id}>
                          <td><code>{r.id}</code></td>
                          <td style={{ fontWeight: 600, fontSize: '0.85rem' }}>{r.requestingAdminName}</td>
                          <td style={{ fontSize: '0.85rem' }}>{r.approvingAdminName}</td>
                          <td style={{ fontSize: '0.85rem' }}>{r.patientName}</td>
                          <td>
                            <span className={`badge ${r.status === 'APPROVED' ? 'badge-green' : r.status === 'PENDING' ? 'badge-amber' : 'badge-red'}`}>
                              {r.status}
                            </span>
                          </td>
                          <td style={{ fontSize: '0.75rem' }}>{new Date(r.requestedAt).toLocaleString()}</td>
                          <td style={{ fontSize: '0.75rem', color: 'var(--accent-warning)' }}>{r.accessExpiresAt !== 'N/A' ? new Date(r.accessExpiresAt).toLocaleString() : '—'}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </div>
          </div>
        )}

        {/* ════════════════ AI ANOMALY DETECTION TAB ════════════════ */}
        {activeTab === 'anomaly' && (
          <div style={{ display: 'flex', flexDirection: 'column', gap: '24px' }}>

            {/* Header Card */}
            <div className="card animate-fade-in" style={{ borderLeft: '3px solid rgba(168,85,247,0.5)' }}>
              <div style={{ display: 'flex', alignItems: 'flex-start', justifyContent: 'space-between', gap: '16px' }}>
                <div>
                  <h3 style={{ display: 'flex', alignItems: 'center', gap: '10px', marginBottom: '8px' }}>
                    <Brain size={22} style={{ color: '#a855f7' }} />
                    AI-Powered Anomaly Detection
                  </h3>
                  <p style={{ color: 'var(--text-secondary)', fontSize: '0.875rem', margin: 0, lineHeight: '1.6' }}>
                    Uses an <strong>Isolation Forest</strong> ML model (scikit-learn) trained on 1,000 synthetic
                    normal access windows. Analyzes the last 200 audit events, groups them by actor into
                    1-hour windows, and flags statistically unusual access patterns.
                  </p>
                </div>
                <button
                  className="btn"
                  id="btn-run-anomaly-detection"
                  onClick={handleDetectAnomalies}
                  disabled={detectingAnomalies}
                  style={{
                    background: detectingAnomalies
                      ? 'rgba(168,85,247,0.3)'
                      : 'linear-gradient(135deg, #7c3aed 0%, #a855f7 100%)',
                    color: '#fff', border: 'none', whiteSpace: 'nowrap', minWidth: '160px',
                  }}
                >
                  {detectingAnomalies
                    ? <><span className="spinner" /> Analyzing...</>
                    : <><Zap size={16} /> Run Detection</>
                  }
                </button>
              </div>
            </div>

            {/* Model Performance Metrics Card */}
            {modelInfo && !modelInfo.error && (
              <div className="card animate-fade-in">
                <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: '16px' }}>
                  <h3 style={{ display: 'flex', alignItems: 'center', gap: '8px', margin: 0 }}>
                    <BarChart2 size={20} style={{ color: '#a855f7' }} />
                    Model Performance (Held-out Evaluation Set)
                  </h3>
                  <button className="btn btn-ghost btn-sm" onClick={() => setShowModelInfo(v => !v)}>
                    {showModelInfo ? <ChevronUp size={14} /> : <ChevronDown size={14} />}
                    {showModelInfo ? 'Less' : 'Details'}
                  </button>
                </div>

                <div style={{ display: 'grid', gridTemplateColumns: 'repeat(4, 1fr)', gap: '12px' }}>
                  {[
                    { label: 'Precision', value: `${(modelInfo.eval_precision * 100).toFixed(1)}%`, tip: 'Of flagged windows, how many were truly anomalous', color: '#68d391' },
                    { label: 'Recall',    value: `${(modelInfo.eval_recall    * 100).toFixed(1)}%`, tip: 'Of all anomalous windows, how many were caught', color: '#63b3ed' },
                    { label: 'F1 Score',  value: `${(modelInfo.eval_f1        * 100).toFixed(1)}%`, tip: 'Harmonic mean of Precision and Recall', color: '#a855f7' },
                    { label: 'Train N',   value: modelInfo.training_samples,                         tip: 'Synthetic normal windows used for training', color: '#f6ad55' },
                  ].map(({ label, value, tip, color }) => (
                    <div key={label} title={tip} style={{
                      background: 'rgba(255,255,255,0.03)', borderRadius: '12px',
                      padding: '16px', textAlign: 'center',
                      border: `1px solid ${color}33`, cursor: 'help',
                    }}>
                      <div style={{ fontSize: '0.7rem', color: 'var(--text-muted)', marginBottom: '6px', textTransform: 'uppercase', letterSpacing: '0.05em' }}>{label}</div>
                      <div style={{ fontWeight: 800, fontSize: '1.4rem', color }}>{value}</div>
                    </div>
                  ))}
                </div>

                {showModelInfo && (
                  <div style={{ marginTop: '16px', padding: '14px', background: 'rgba(0,0,0,0.15)', borderRadius: '10px', fontSize: '0.8rem', color: 'var(--text-secondary)' }}>
                    <div style={{ marginBottom: '8px', fontWeight: 600, color: 'var(--text-primary)' }}>Model Configuration</div>
                    <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '6px' }}>
                      <div>Algorithm: <code>{modelInfo.algorithm}</code></div>
                      <div>Estimators: <code>{modelInfo.n_estimators}</code></div>
                      <div>Contamination: <code>{modelInfo.contamination}</code> (5% expected anomaly rate)</div>
                      <div>Training set: <code>{modelInfo.training_samples}</code> synthetic normal windows</div>
                    </div>
                    <div style={{ marginTop: '10px', fontWeight: 600, color: 'var(--text-primary)', marginBottom: '4px' }}>Features (7 per actor window)</div>
                    <div style={{ display: 'flex', flexWrap: 'wrap', gap: '6px' }}>
                      {(modelInfo.features || []).map(f => (
                        <code key={f} style={{ background: 'rgba(168,85,247,0.15)', color: '#a855f7', padding: '2px 8px', borderRadius: '6px' }}>{f}</code>
                      ))}
                    </div>
                  </div>
                )}
              </div>
            )}

            {/* Detection Results */}
            {anomalyResult && (
              <div className="animate-fade-in" style={{ display: 'flex', flexDirection: 'column', gap: '16px' }}>

                {/* Summary Banner */}
                <div className={`alert ${anomalyResult.anomalies_detected ? 'alert-danger' : 'alert-success'}`} style={{ fontSize: '0.9rem' }}>
                  {anomalyResult.anomalies_detected
                    ? <AlertCircle size={18} />
                    : <CheckCircle size={18} />
                  }
                  <div>
                    <strong>
                      {anomalyResult.anomalies_detected
                        ? `⚠️ ${anomalyResult.flags?.length || 0} anomal${anomalyResult.flags?.length === 1 ? 'y' : 'ies'} detected`
                        : '✓ No anomalies detected'
                      }
                    </strong>
                    <div style={{ fontSize: '0.8rem', marginTop: '4px' }}>
                      {anomalyResult.details}
                      {' '}Risk score: <strong>{anomalyResult.risk_score}/100</strong>
                      {' '}• Events analyzed: <strong>{anomalyResult.events_analyzed}</strong>
                    </div>
                  </div>
                </div>

                {/* Risk Score Meter */}
                <div className="card">
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '10px' }}>
                    <span style={{ fontWeight: 600, display: 'flex', alignItems: 'center', gap: '6px' }}>
                      <TrendingUp size={16} style={{ color: '#a855f7' }} /> Overall Risk Score
                    </span>
                    <span style={{
                      fontWeight: 800, fontSize: '1.2rem',
                      color: anomalyResult.risk_score > 60 ? '#fc8181'
                        : anomalyResult.risk_score > 30 ? '#f6ad55' : '#68d391',
                    }}>
                      {anomalyResult.risk_score} / 100
                    </span>
                  </div>
                  <div style={{ background: 'rgba(255,255,255,0.08)', borderRadius: '100px', height: '12px', overflow: 'hidden' }}>
                    <div style={{
                      height: '100%',
                      width: `${anomalyResult.risk_score}%`,
                      borderRadius: '100px',
                      background: anomalyResult.risk_score > 60
                        ? 'linear-gradient(90deg,#fc8181,#f56565)'
                        : anomalyResult.risk_score > 30
                        ? 'linear-gradient(90deg,#f6ad55,#ed8936)'
                        : 'linear-gradient(90deg,#68d391,#48bb78)',
                      transition: 'width 0.8s ease',
                    }} />
                  </div>
                </div>

                {/* Anomaly Flags */}
                {anomalyResult.flags?.length > 0 ? (
                  <div className="card">
                    <h3 style={{ marginBottom: '16px', display: 'flex', alignItems: 'center', gap: '8px' }}>
                      <AlertTriangle size={18} style={{ color: 'var(--accent-danger)' }} />
                      Anomalous Access Patterns
                    </h3>
                    <div style={{ display: 'flex', flexDirection: 'column', gap: '12px' }}>
                      {anomalyResult.flags.map((flag, i) => (
                        <div key={i} style={{
                          padding: '16px', borderRadius: '12px',
                          background: `${severityColor(flag.severity)}11`,
                          border: `1px solid ${severityColor(flag.severity)}44`,
                        }}>
                          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: '8px' }}>
                            <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
                              <span style={{
                                fontWeight: 700, fontSize: '0.7rem', letterSpacing: '0.08em',
                                background: `${severityColor(flag.severity)}33`,
                                color: severityColor(flag.severity),
                                padding: '2px 8px', borderRadius: '6px',
                                border: `1px solid ${severityColor(flag.severity)}66`,
                              }}>
                                {flag.severity}
                              </span>
                              <span style={{ fontWeight: 600, fontSize: '0.85rem' }}>
                                Actor: <code style={{ background: 'rgba(255,255,255,0.08)', padding: '1px 6px', borderRadius: '4px' }}>{flag.actor || 'unknown'}</code>
                              </span>
                            </div>
                            {flag.anomaly_score !== undefined && (
                              <span style={{ fontSize: '0.75rem', color: 'var(--text-muted)' }}>
                                Anomaly score: <strong>{flag.anomaly_score}</strong>
                              </span>
                            )}
                          </div>
                          <div style={{ fontSize: '0.85rem', color: 'var(--text-secondary)', marginBottom: '10px' }}>
                            {flag.description}
                          </div>
                          {flag.features && (
                            <div style={{ display: 'flex', flexWrap: 'wrap', gap: '8px', fontSize: '0.75rem' }}>
                              {Object.entries(flag.features).map(([k, v]) => (
                                <span key={k} style={{ background: 'rgba(255,255,255,0.06)', padding: '3px 8px', borderRadius: '6px', color: 'var(--text-muted)' }}>
                                  {k.replace(/_/g, ' ')}: <strong style={{ color: 'var(--text-secondary)' }}>{String(v)}</strong>
                                </span>
                              ))}
                            </div>
                          )}
                        </div>
                      ))}
                    </div>
                  </div>
                ) : (
                  <div className="card" style={{ textAlign: 'center', padding: '40px' }}>
                    <CheckCircle size={40} style={{ color: '#68d391', margin: '0 auto 12px' }} />
                    <div style={{ fontWeight: 600, color: '#68d391', marginBottom: '6px' }}>All Clear</div>
                    <div style={{ color: 'var(--text-muted)', fontSize: '0.875rem' }}>
                      No anomalous access patterns detected in the analyzed audit events.
                    </div>
                  </div>
                )}
              </div>
            )}

            {/* Info Panel when no result yet */}
            {!anomalyResult && !detectingAnomalies && (
              <div className="card animate-fade-in" style={{ textAlign: 'center', padding: '48px 32px' }}>
                <Brain size={48} style={{ color: 'rgba(168,85,247,0.4)', margin: '0 auto 16px' }} />
                <h3 style={{ marginBottom: '10px', color: 'var(--text-secondary)' }}>Ready to Analyze</h3>
                <p style={{ color: 'var(--text-muted)', fontSize: '0.875rem', maxWidth: '400px', margin: '0 auto 20px' }}>
                  Click <strong>Run Detection</strong> to analyze the last 200 audit events using the Isolation Forest model.
                  The model is already trained and ready — analysis takes under a second.
                </p>
                <div className="alert" style={{ background: 'rgba(168,85,247,0.08)', border: '1px solid rgba(168,85,247,0.2)', fontSize: '0.8rem', display: 'inline-flex', gap: '8px', padding: '10px 16px', borderRadius: '10px' }}>
                  <Info size={14} style={{ color: '#a855f7', flexShrink: 0 }} />
                  <span style={{ color: 'var(--text-secondary)' }}>
                    The model groups events by actor into 1-hour windows and flags any window with access patterns that deviate significantly from the 1,000 normal training examples.
                  </span>
                </div>
              </div>
            )}
          </div>
        )}
      </main>
    </div>
  );
}
