import { useState, useEffect, useCallback } from 'react';
import { FileText, Clock, Filter, Pencil, Trash2, X, Save, AlertTriangle, ShieldAlert } from 'lucide-react';
import toast from 'react-hot-toast';
import axiosInstance from '../../api/axiosInstance';
import Sidebar from '../../components/Sidebar';

const CATEGORIES = [
  'LAB_REPORT', 'PRESCRIPTION', 'RADIOLOGY', 'SURGICAL_NOTES',
  'VACCINATION', 'GENERAL_CHECKUP', 'MENTAL_HEALTH', 'DENTAL',
];

const categoryColors = {
  LAB_REPORT: 'blue', PRESCRIPTION: 'green', RADIOLOGY: 'purple',
  SURGICAL_NOTES: 'red', VACCINATION: 'teal', GENERAL_CHECKUP: 'green',
  MENTAL_HEALTH: 'amber', DENTAL: 'blue',
};

/* ─── Edit Modal ───────────────────────────────────────────────────── */
function EditModal({ record, onClose, onSaved }) {
  const [form, setForm] = useState({
    title: record.title || '',
    content: record.content || '',
    category: record.category || 'LAB_REPORT',
  });
  const [saving, setSaving] = useState(false);

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (!form.title.trim()) { toast.error('Title is required'); return; }
    setSaving(true);
    try {
      await axiosInstance.put(`/api/patient/records/${record.id}`, {
        title: form.title.trim(),
        content: form.content.trim(),
        category: form.category,
      });
      toast.success('Record updated & re-encrypted 🔒');
      onSaved();
    } catch (err) {
      toast.error(err.response?.data?.message || err.response?.data?.error || 'Update failed');
    } finally {
      setSaving(false);
    }
  };

  return (
    <div style={overlayStyle} onClick={onClose} role="dialog" aria-modal="true" aria-label="Edit Record">
      <div style={modalStyle} onClick={e => e.stopPropagation()}>
        {/* Header */}
        <div style={modalHeaderStyle}>
          <div style={{ display: 'flex', alignItems: 'center', gap: '10px' }}>
            <div style={modalIconStyle('#63b3ed')}>
              <Pencil size={18} color="#63b3ed" />
            </div>
            <div>
              <h2 style={{ fontSize: '1.1rem', fontWeight: 700, color: 'var(--text-primary)', margin: 0 }}>
                Edit Medical Record
              </h2>
              <p style={{ fontSize: '0.75rem', color: 'var(--text-muted)', margin: 0 }}>
                Content will be re-encrypted with AES-256-GCM
              </p>
            </div>
          </div>
          <button id="edit-modal-close" onClick={onClose} style={iconBtnStyle} aria-label="Close">
            <X size={20} />
          </button>
        </div>

        {/* Encryption note */}
        <div style={infoBoxStyle}>
          🔒 Saving will re-encrypt your record with a fresh IV — old ciphertext is replaced.
        </div>

        {/* Form */}
        <form onSubmit={handleSubmit}>
          <div className="form-group">
            <label className="form-label" htmlFor="edit-title">Record Title *</label>
            <input
              id="edit-title"
              className="form-input"
              value={form.title}
              onChange={e => setForm({ ...form, title: e.target.value })}
              placeholder="Record title"
              required
            />
          </div>

          <div className="form-group">
            <label className="form-label" htmlFor="edit-category">Category *</label>
            <select
              id="edit-category"
              className="form-select"
              value={form.category}
              onChange={e => setForm({ ...form, category: e.target.value })}
            >
              {CATEGORIES.map(cat => (
                <option key={cat} value={cat}>{cat.replace(/_/g, ' ')}</option>
              ))}
            </select>
          </div>

          <div className="form-group">
            <label className="form-label" htmlFor="edit-content">Content / Notes</label>
            <textarea
              id="edit-content"
              className="form-textarea"
              value={form.content}
              onChange={e => setForm({ ...form, content: e.target.value })}
              placeholder="Medical notes, test results, observations..."
              style={{ minHeight: '130px' }}
            />
          </div>

          <div style={{ display: 'flex', gap: '10px', marginTop: '4px' }}>
            <button
              type="button"
              id="edit-cancel-btn"
              className="btn btn-ghost"
              onClick={onClose}
              style={{ flex: 1 }}
              disabled={saving}
            >
              Cancel
            </button>
            <button
              type="submit"
              id="edit-save-btn"
              className="btn btn-primary"
              style={{ flex: 2 }}
              disabled={saving}
            >
              {saving
                ? <><span className="spinner" /> Encrypting & Saving...</>
                : <><Save size={16} /> Save Changes</>
              }
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}

/* ─── Delete Confirmation Dialog ──────────────────────────────────── */
function DeleteDialog({ record, onClose, onDeleted }) {
  const [deleting, setDeleting] = useState(false);

  const handleDelete = async () => {
    setDeleting(true);
    try {
      await axiosInstance.delete(`/api/patient/records/${record.id}`);
      toast.success('Record deleted (soft-deleted — audit trail preserved)');
      onDeleted();
    } catch (err) {
      toast.error(err.response?.data?.message || err.response?.data?.error || 'Delete failed');
      setDeleting(false);
    }
  };

  return (
    <div style={overlayStyle} onClick={onClose} role="dialog" aria-modal="true" aria-label="Delete Record">
      <div style={{ ...modalStyle, maxWidth: '440px' }} onClick={e => e.stopPropagation()}>
        {/* Header */}
        <div style={modalHeaderStyle}>
          <div style={{ display: 'flex', alignItems: 'center', gap: '10px' }}>
            <div style={modalIconStyle('#fc8181')}>
              <AlertTriangle size={18} color="#fc8181" />
            </div>
            <h2 style={{ fontSize: '1.1rem', fontWeight: 700, color: 'var(--text-primary)', margin: 0 }}>
              Delete Medical Record
            </h2>
          </div>
          <button id="delete-dialog-close" onClick={onClose} style={iconBtnStyle} aria-label="Close">
            <X size={20} />
          </button>
        </div>

        <p style={{ color: 'var(--text-secondary)', fontSize: '0.95rem', margin: '0 0 12px 0' }}>
          Are you sure you want to delete this medical record?
        </p>

        {/* Record preview */}
        <div style={{
          background: 'rgba(252,129,129,0.06)',
          border: '1px solid rgba(252,129,129,0.25)',
          borderRadius: 'var(--radius-md)',
          padding: '12px 16px',
          marginBottom: '16px',
        }}>
          <div style={{ fontWeight: 600, color: 'var(--text-primary)', marginBottom: '4px' }}>
            {record.title}
          </div>
          <div style={{ fontSize: '0.8rem', color: 'var(--text-muted)' }}>
            {record.category.replace(/_/g, ' ')} · {new Date(record.uploadTimestamp).toLocaleDateString()}
          </div>
        </div>

        {/* Security notice */}
        <div style={{ ...infoBoxStyle, background: 'rgba(252,129,129,0.08)', borderColor: 'rgba(252,129,129,0.2)', color: 'var(--accent-danger)', marginBottom: '20px' }}>
          <ShieldAlert size={14} style={{ flexShrink: 0 }} />
          This removes the record from normal access. The audit trail is preserved for compliance.
          Doctors with consent will no longer be able to view this record.
        </div>

        <div style={{ display: 'flex', gap: '10px' }}>
          <button
            id="delete-cancel-btn"
            className="btn btn-ghost"
            onClick={onClose}
            style={{ flex: 1 }}
            disabled={deleting}
          >
            Cancel
          </button>
          <button
            id="delete-confirm-btn"
            className="btn"
            onClick={handleDelete}
            style={{
              flex: 1,
              background: 'var(--gradient-danger)',
              color: 'white',
              border: 'none',
              fontWeight: 600,
            }}
            disabled={deleting}
          >
            {deleting
              ? <><span className="spinner" /> Deleting...</>
              : <><Trash2 size={16} /> Delete Record</>
            }
          </button>
        </div>
      </div>
    </div>
  );
}

/* ─── Main Page ────────────────────────────────────────────────────── */
export default function PatientRecords() {
  const [records, setRecords] = useState([]);
  const [loading, setLoading] = useState(true);
  const [filter, setFilter] = useState('');
  const [expanded, setExpanded] = useState(null);

  // Modal/dialog state
  const [editRecord, setEditRecord] = useState(null);   // null = closed; record = open
  const [deleteRecord, setDeleteRecord] = useState(null);

  const fetchRecords = useCallback(() => {
    setLoading(true);
    axiosInstance.get('/api/patient/records')
      .then(res => setRecords(res.data))
      .catch(() => toast.error('Failed to load records'))
      .finally(() => setLoading(false));
  }, []);

  useEffect(() => { fetchRecords(); }, [fetchRecords]);

  const handleEditSaved = () => {
    setEditRecord(null);
    fetchRecords();
  };

  const handleDeleted = () => {
    setDeleteRecord(null);
    fetchRecords();
  };

  const filtered = records.filter(r => !filter || r.category === filter);
  const categories = [...new Set(records.map(r => r.category))];

  return (
    <div className="app-layout">
      <Sidebar />
      <main className="main-content">
        <div className="page-header animate-fade-in">
          <h1 className="page-title">My Medical Records</h1>
          <p className="page-subtitle">All records are decrypted in real-time — never stored in plaintext</p>
        </div>

        {/* Filter Bar */}
        <div className="card animate-fade-in mb-lg" style={{ padding: '12px 16px' }}>
          <div className="flex items-center gap-md flex-wrap">
            <Filter size={16} style={{ color: 'var(--text-muted)' }} />
            <button
              id="filter-all"
              className={`btn btn-sm ${!filter ? 'btn-primary' : 'btn-ghost'}`}
              onClick={() => setFilter('')}
            >All</button>
            {categories.map(cat => (
              <button
                key={cat}
                id={`filter-${cat}`}
                className={`btn btn-sm ${filter === cat ? 'btn-primary' : 'btn-ghost'}`}
                onClick={() => setFilter(cat)}
              >
                {cat.replace(/_/g, ' ')}
              </button>
            ))}
          </div>
        </div>

        {loading ? (
          <div className="loading-overlay">
            <div className="spinner" />
            <span>Decrypting records...</span>
          </div>
        ) : filtered.length === 0 ? (
          <div className="empty-state card">
            <div className="empty-state-icon">📄</div>
            <div className="empty-state-title">No records found</div>
            <div className="empty-state-subtitle">
              {filter ? `No ${filter.replace(/_/g, ' ')} records` : 'Upload your first medical record'}
            </div>
          </div>
        ) : (
          <div className="stagger-children" style={{ display: 'flex', flexDirection: 'column', gap: '12px' }}>
            {filtered.map(r => (
              <div
                key={r.id}
                id={`record-card-${r.id}`}
                className="record-card animate-fade-in"
                style={{ cursor: 'pointer' }}
                onClick={() => setExpanded(expanded === r.id ? null : r.id)}
              >
                {/* Card header row */}
                <div className="record-card-header">
                  <div className="flex items-center gap-sm">
                    <FileText size={18} style={{ color: 'var(--accent-primary)', flexShrink: 0 }} />
                    <span className="record-title">{r.title}</span>
                  </div>

                  {/* Right side: badge + action buttons */}
                  <div className="flex items-center gap-sm" onClick={e => e.stopPropagation()}>
                    <span className={`badge badge-${categoryColors[r.category] || 'blue'}`}>
                      {r.category.replace(/_/g, ' ')}
                    </span>
                    {r.hasFile && <span className="badge badge-teal">📎 File</span>}

                    {/* Edit button */}
                    <button
                      id={`edit-btn-${r.id}`}
                      title="Edit record"
                      aria-label="Edit record"
                      onClick={() => setEditRecord(r)}
                      style={actionBtnStyle('var(--accent-primary)')}
                    >
                      <Pencil size={14} />
                    </button>

                    {/* Delete button */}
                    <button
                      id={`delete-btn-${r.id}`}
                      title="Delete record"
                      aria-label="Delete record"
                      onClick={() => setDeleteRecord(r)}
                      style={actionBtnStyle('var(--accent-danger)')}
                    >
                      <Trash2 size={14} />
                    </button>
                  </div>
                </div>

                {/* Meta row */}
                <div className="record-meta">
                  <Clock size={12} />
                  {new Date(r.uploadTimestamp).toLocaleString()}
                  {r.originalFilename && (
                    <span>• 📎 {r.originalFilename}</span>
                  )}
                </div>

                {/* Expanded content */}
                {expanded === r.id && r.content && (
                  <div style={{
                    marginTop: '12px',
                    padding: '12px',
                    background: 'rgba(255,255,255,0.03)',
                    borderRadius: '8px',
                    fontSize: '0.875rem',
                    color: 'var(--text-secondary)',
                    lineHeight: '1.7',
                    borderLeft: '3px solid var(--accent-primary)',
                    animation: 'fadeIn 0.3s ease',
                    whiteSpace: 'pre-wrap',
                  }}>
                    {r.content}
                  </div>
                )}
              </div>
            ))}
          </div>
        )}
      </main>

      {/* Edit Modal */}
      {editRecord && (
        <EditModal
          record={editRecord}
          onClose={() => setEditRecord(null)}
          onSaved={handleEditSaved}
        />
      )}

      {/* Delete Confirmation Dialog */}
      {deleteRecord && (
        <DeleteDialog
          record={deleteRecord}
          onClose={() => setDeleteRecord(null)}
          onDeleted={handleDeleted}
        />
      )}
    </div>
  );
}

/* ─── Inline styles (keeps everything self-contained) ──────────────── */
const overlayStyle = {
  position: 'fixed',
  inset: 0,
  background: 'rgba(0,0,0,0.65)',
  backdropFilter: 'blur(6px)',
  display: 'flex',
  alignItems: 'center',
  justifyContent: 'center',
  zIndex: 1000,
  padding: '16px',
  animation: 'fadeIn 0.15s ease',
};

const modalStyle = {
  background: 'linear-gradient(135deg, rgba(13,21,38,0.98) 0%, rgba(10,15,30,0.98) 100%)',
  border: '1px solid rgba(255,255,255,0.12)',
  borderRadius: '16px',
  padding: '24px',
  width: '100%',
  maxWidth: '560px',
  boxShadow: '0 20px 60px rgba(0,0,0,0.6), 0 0 0 1px rgba(99,179,237,0.1)',
  animation: 'slideUp 0.2s cubic-bezier(0.34,1.56,0.64,1)',
};

const modalHeaderStyle = {
  display: 'flex',
  alignItems: 'center',
  justifyContent: 'space-between',
  marginBottom: '16px',
};

const modalIconStyle = (color) => ({
  width: '36px',
  height: '36px',
  borderRadius: '10px',
  background: `${color}18`,
  border: `1px solid ${color}30`,
  display: 'flex',
  alignItems: 'center',
  justifyContent: 'center',
  flexShrink: 0,
});

const iconBtnStyle = {
  background: 'rgba(255,255,255,0.05)',
  border: '1px solid rgba(255,255,255,0.1)',
  borderRadius: '8px',
  color: 'var(--text-muted)',
  cursor: 'pointer',
  padding: '6px',
  display: 'flex',
  alignItems: 'center',
  transition: 'all 0.15s',
};

const infoBoxStyle = {
  display: 'flex',
  alignItems: 'flex-start',
  gap: '8px',
  background: 'rgba(99,179,237,0.08)',
  border: '1px solid rgba(99,179,237,0.2)',
  borderRadius: '8px',
  padding: '10px 14px',
  fontSize: '0.8rem',
  color: 'var(--accent-primary)',
  marginBottom: '16px',
  lineHeight: 1.5,
};

const actionBtnStyle = (color) => ({
  background: `${color}14`,
  border: `1px solid ${color}30`,
  borderRadius: '8px',
  color: color,
  cursor: 'pointer',
  padding: '6px 8px',
  display: 'flex',
  alignItems: 'center',
  justifyContent: 'center',
  transition: 'all 0.15s',
  flexShrink: 0,
});
