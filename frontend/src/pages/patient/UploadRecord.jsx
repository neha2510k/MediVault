import { useState, useRef, useCallback } from 'react';
import { Upload, FileText, AlertCircle, CheckCircle, X } from 'lucide-react';
import toast from 'react-hot-toast';
import axiosInstance from '../../api/axiosInstance';
import Sidebar from '../../components/Sidebar';

const CATEGORIES = [
  'LAB_REPORT', 'PRESCRIPTION', 'RADIOLOGY', 'SURGICAL_NOTES',
  'VACCINATION', 'GENERAL_CHECKUP', 'MENTAL_HEALTH', 'DENTAL'
];

const ALLOWED_TYPES = {
  'application/pdf': 'PDF',
  'image/png': 'PNG',
  'image/jpeg': 'JPG/JPEG',
  'application/msword': 'DOC',
  'application/vnd.openxmlformats-officedocument.wordprocessingml.document': 'DOCX',
};
const ALLOWED_EXTENSIONS = ['.pdf', '.png', '.jpg', '.jpeg', '.doc', '.docx'];
const MAX_FILE_BYTES = 10 * 1024 * 1024; // 10 MB

function formatBytes(bytes) {
  if (bytes < 1024) return bytes + ' B';
  if (bytes < 1024 * 1024) return (bytes / 1024).toFixed(1) + ' KB';
  return (bytes / (1024 * 1024)).toFixed(2) + ' MB';
}

export default function UploadRecord() {
  const [form, setForm] = useState({ title: '', content: '', category: 'LAB_REPORT' });
  const [file, setFile] = useState(null);
  const [fileError, setFileError] = useState('');
  const [loading, setLoading] = useState(false);
  const [success, setSuccess] = useState(null);
  const [dragOver, setDragOver] = useState(false);

  // useRef to reliably trigger the hidden file input from any event
  const fileInputRef = useRef(null);

  const validateAndSetFile = useCallback((selectedFile) => {
    setFileError('');
    if (!selectedFile) return;

    // Check file size
    if (selectedFile.size > MAX_FILE_BYTES) {
      setFileError(`File is too large (${formatBytes(selectedFile.size)}). Maximum allowed size is 10 MB.`);
      setFile(null);
      return;
    }

    // Check MIME type (primary) or extension (fallback, e.g. for .docx on some browsers)
    const mimeOk = ALLOWED_TYPES[selectedFile.type];
    const extOk = ALLOWED_EXTENSIONS.some(ext =>
      selectedFile.name.toLowerCase().endsWith(ext)
    );
    if (!mimeOk && !extOk) {
      setFileError(`Unsupported file type "${selectedFile.name}". Allowed: PDF, PNG, JPG/JPEG, DOC, DOCX.`);
      setFile(null);
      return;
    }

    setFile(selectedFile);
  }, []);

  const handleFileInputChange = (e) => {
    validateAndSetFile(e.target.files[0] || null);
    // Reset input so the same file can be re-selected after removal
    e.target.value = '';
  };

  const handleDropzoneClick = () => {
    // Use ref — guaranteed to work in Chrome/React even with display:none
    if (fileInputRef.current) {
      fileInputRef.current.click();
    }
  };

  const handleDragOver = (e) => {
    e.preventDefault();
    e.stopPropagation();
    setDragOver(true);
  };

  const handleDragLeave = (e) => {
    e.preventDefault();
    e.stopPropagation();
    setDragOver(false);
  };

  const handleDrop = (e) => {
    e.preventDefault();
    e.stopPropagation();
    setDragOver(false);
    const dropped = e.dataTransfer.files[0];
    if (dropped) validateAndSetFile(dropped);
  };

  const handleRemoveFile = (e) => {
    // Stop propagation so the dropzone click handler doesn't fire
    e.stopPropagation();
    setFile(null);
    setFileError('');
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (fileError) {
      toast.error('Please fix file errors before submitting.');
      return;
    }
    setLoading(true);
    setSuccess(null);
    try {
      const formData = new FormData();
      formData.append('title', form.title);
      formData.append('content', form.content);
      formData.append('category', form.category);
      if (file) formData.append('file', file);

      const res = await axiosInstance.post('/api/patient/records', formData, {
        headers: { 'Content-Type': 'multipart/form-data' },
      });

      setSuccess(res.data);
      setForm({ title: '', content: '', category: 'LAB_REPORT' });
      setFile(null);
      setFileError('');
      toast.success('Record uploaded and encrypted! 🔒');
    } catch (err) {
      toast.error(err.response?.data?.message || 'Upload failed');
    } finally {
      setLoading(false);
    }
  };

  const dropzoneBorderColor = dragOver
    ? 'var(--accent-primary)'
    : file
    ? 'var(--accent-secondary)'
    : fileError
    ? '#fc8181'
    : 'var(--border-glass)';

  const dropzoneBg = dragOver
    ? 'rgba(99,179,237,0.08)'
    : file
    ? 'rgba(104,211,145,0.05)'
    : 'rgba(255,255,255,0.02)';

  return (
    <div className="app-layout">
      <Sidebar />
      <main className="main-content">
        <div className="page-header animate-fade-in">
          <h1 className="page-title">Upload Medical Record</h1>
          <p className="page-subtitle">Records are encrypted with AES-256-GCM before storage</p>
        </div>

        <div style={{ maxWidth: '640px' }}>
          {/* Encryption notice */}
          <div className="alert alert-info animate-fade-in mb-lg">
            <span>🔒</span>
            <div>
              <strong>End-to-end encryption:</strong> Your record title and content are encrypted with AES-256-GCM
              before being stored in the database. The encryption key never leaves the server.
            </div>
          </div>

          {success && (
            <div className="alert alert-success animate-fade-in mb-lg">
              <CheckCircle size={16} />
              <div>
                Record uploaded successfully! ID: <code>{success.recordId}</code> — Category: {success.category}
              </div>
            </div>
          )}

          <div className="card animate-fade-in">
            <form onSubmit={handleSubmit}>
              <div className="form-group">
                <label className="form-label">Record Title *</label>
                <input
                  id="upload-title"
                  className="form-input"
                  placeholder="e.g., Blood Test Results - September 2025"
                  value={form.title}
                  onChange={e => setForm({ ...form, title: e.target.value })}
                  required
                />
              </div>

              <div className="form-group">
                <label className="form-label">Category *</label>
                <select
                  id="upload-category"
                  className="form-select"
                  value={form.category}
                  onChange={e => setForm({ ...form, category: e.target.value })}
                >
                  {CATEGORIES.map(cat => (
                    <option key={cat} value={cat}>
                      {cat.replace(/_/g, ' ')}
                    </option>
                  ))}
                </select>
                <span className="text-xs" style={{ color: 'var(--text-muted)', marginTop: '4px' }}>
                  Category determines which doctors with consent can access this record
                </span>
              </div>

              <div className="form-group">
                <label className="form-label">Content / Notes</label>
                <textarea
                  id="upload-content"
                  className="form-textarea"
                  placeholder="Enter medical notes, test results, observations, or prescription details..."
                  value={form.content}
                  onChange={e => setForm({ ...form, content: e.target.value })}
                  style={{ minHeight: '140px' }}
                />
              </div>

              <div className="form-group">
                <label className="form-label">Attach File (Optional)</label>

                {/* Hidden native file input — triggered via ref */}
                <input
                  ref={fileInputRef}
                  id="file-input"
                  type="file"
                  style={{ display: 'none' }}
                  accept=".pdf,.jpg,.jpeg,.png,.doc,.docx"
                  onChange={handleFileInputChange}
                />

                {/* Dropzone — click or drag-and-drop */}
                <div
                  role="button"
                  tabIndex={0}
                  aria-label="Attach file — click to browse or drag and drop"
                  style={{
                    border: `2px dashed ${dropzoneBorderColor}`,
                    borderRadius: 'var(--radius-md)',
                    padding: '24px',
                    textAlign: 'center',
                    cursor: 'pointer',
                    transition: 'all 0.2s',
                    background: dropzoneBg,
                    outline: 'none',
                    userSelect: 'none',
                  }}
                  onClick={handleDropzoneClick}
                  onKeyDown={e => { if (e.key === 'Enter' || e.key === ' ') handleDropzoneClick(); }}
                  onDragOver={handleDragOver}
                  onDragLeave={handleDragLeave}
                  onDrop={handleDrop}
                >
                  {file ? (
                    <div style={{ color: 'var(--accent-secondary)' }}>
                      <FileText size={28} style={{ marginBottom: '8px' }} />
                      <div style={{ fontWeight: 600, wordBreak: 'break-all' }}>{file.name}</div>
                      <div style={{ fontSize: '0.75rem', color: 'var(--text-muted)', marginTop: '4px' }}>
                        {ALLOWED_TYPES[file.type] || file.name.split('.').pop().toUpperCase()} &nbsp;·&nbsp; {formatBytes(file.size)}
                      </div>
                      <button
                        type="button"
                        onClick={handleRemoveFile}
                        style={{
                          marginTop: '12px',
                          display: 'inline-flex',
                          alignItems: 'center',
                          gap: '4px',
                          fontSize: '0.78rem',
                          color: '#fc8181',
                          background: 'rgba(252,129,129,0.1)',
                          border: '1px solid rgba(252,129,129,0.3)',
                          borderRadius: '6px',
                          padding: '4px 10px',
                          cursor: 'pointer',
                        }}
                      >
                        <X size={13} /> Remove file
                      </button>
                    </div>
                  ) : (
                    <div style={{ color: 'var(--text-muted)' }}>
                      <Upload size={28} style={{ marginBottom: '8px' }} />
                      <div style={{ fontWeight: 500 }}>Click to upload a PDF, image, or document</div>
                      <div style={{ fontSize: '0.75rem', marginTop: '6px' }}>
                        or drag &amp; drop here
                      </div>
                      <div style={{ fontSize: '0.72rem', marginTop: '4px', opacity: 0.7 }}>
                        PDF, PNG, JPG, DOC, DOCX &nbsp;·&nbsp; Max 10 MB
                      </div>
                    </div>
                  )}
                </div>

                {/* File validation error */}
                {fileError && (
                  <div style={{
                    display: 'flex',
                    alignItems: 'center',
                    gap: '6px',
                    marginTop: '8px',
                    color: '#fc8181',
                    fontSize: '0.82rem',
                  }}>
                    <AlertCircle size={14} />
                    {fileError}
                  </div>
                )}
              </div>

              <button
                id="upload-submit"
                type="submit"
                className="btn btn-primary btn-full btn-lg"
                disabled={loading || !!fileError}
              >
                {loading
                  ? <><span className="spinner" /> Encrypting &amp; Uploading...</>
                  : <><Upload size={18} /> Upload &amp; Encrypt Record</>
                }
              </button>
            </form>
          </div>
        </div>
      </main>
    </div>
  );
}
