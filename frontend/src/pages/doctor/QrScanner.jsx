import { useState, useRef, useEffect, useCallback } from 'react';
import {
  QrCode, Zap, Lock, AlertTriangle, Shield, FileText,
  CheckCircle, Clock, Search, ArrowRight, Camera, CameraOff, Video,
  Upload, X, Image as ImageIcon,
} from 'lucide-react';
import toast from 'react-hot-toast';
import axiosInstance from '../../api/axiosInstance';
import Sidebar from '../../components/Sidebar';
import { useAuth } from '../../context/AuthContext';

/**
 * QrScanner — Doctor/Admin page for scanning emergency QR codes.
 *
 * THREE INPUT METHODS:
 *   A. Camera scan — uses html5-qrcode to detect QR codes via webcam
 *   B. Image upload — decode QR from a PNG/JPG/JPEG/WebP file (client-side only)
 *   C. Manual entry — paste/type the UUID token (fallback)
 *
 * TWO ACCESS MODES:
 *   1. Critical Info (instant) — shows GENERAL_CHECKUP records immediately
 *   2. Full Access Request — returns patient ID for break-glass form
 *
 * Both modes call backend endpoints that validate the token, check expiry,
 * and audit-log the access with isBreakGlass=true.
 *
 * SECURITY: This page does NOT bypass authentication, token validation, expiry,
 * invalidation, consent rules, or audit logging. All validation stays server-side.
 * QR images are processed entirely in the browser — never uploaded to the backend.
 */

const ALLOWED_IMAGE_TYPES = ['image/png', 'image/jpeg', 'image/jpg', 'image/webp'];
const MAX_IMAGE_SIZE_MB = 10;
const MAX_IMAGE_SIZE_BYTES = MAX_IMAGE_SIZE_MB * 1024 * 1024;

export default function QrScanner() {
  const { user } = useAuth();
  const [token, setToken] = useState('');
  const [scanning, setScanning] = useState(false);
  const [result, setResult] = useState(null);
  const [mode, setMode] = useState('critical'); // 'critical' | 'full'

  // Camera state
  const [cameraActive, setCameraActive] = useState(false);
  const [cameraError, setCameraError] = useState('');
  const [cameraStarting, setCameraStarting] = useState(false);
  const scannerRef = useRef(null);
  const scannerDivId = 'qr-camera-reader';

  // Image upload state
  const [uploadPreview, setUploadPreview] = useState(null);  // data URL for preview
  const [uploadError, setUploadError] = useState('');
  const [uploadDecoding, setUploadDecoding] = useState(false);
  const fileInputRef = useRef(null);

  // Cleanup camera on unmount
  useEffect(() => {
    return () => {
      stopCamera();
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  // ═══════════════════════════════════════════════════════════════
  // CAMERA SCANNING (method A)
  // ═══════════════════════════════════════════════════════════════

  const startCamera = useCallback(async () => {
    setCameraError('');
    setCameraStarting(true);
    try {
      const { Html5Qrcode } = await import('html5-qrcode');

      if (scannerRef.current) {
        try { await scannerRef.current.stop(); } catch { /* ignore */ }
        scannerRef.current.clear();
      }

      const scanner = new Html5Qrcode(scannerDivId);
      scannerRef.current = scanner;

      await scanner.start(
        { facingMode: 'environment' },
        { fps: 10, qrbox: { width: 250, height: 250 }, aspectRatio: 1.0 },
        (decodedText) => {
          const trimmed = decodedText.trim();
          if (/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(trimmed)) {
            setToken(trimmed);
            toast.success('QR code detected! Token populated — click "Scan Token" to proceed.');
            stopCamera();
          }
        },
        () => {}
      );

      setCameraActive(true);
    } catch (err) {
      const msg = err?.message || String(err);
      if (msg.includes('NotAllowedError') || msg.includes('Permission')) {
        setCameraError('Camera permission denied. Please allow camera access in your browser settings.');
      } else if (msg.includes('NotFoundError') || msg.includes('no camera')) {
        setCameraError('No camera found. Connect a webcam or use image upload / manual token entry.');
      } else {
        setCameraError(`Camera error: ${msg}`);
      }
      setCameraActive(false);
    } finally {
      setCameraStarting(false);
    }
  }, []);

  const stopCamera = useCallback(async () => {
    if (scannerRef.current) {
      try {
        const state = scannerRef.current.getState();
        if (state === 2 || state === 3) {
          await scannerRef.current.stop();
        }
        scannerRef.current.clear();
      } catch { /* ignore */ }
      scannerRef.current = null;
    }
    setCameraActive(false);
    setCameraError('');
  }, []);

  // ═══════════════════════════════════════════════════════════════
  // IMAGE UPLOAD SCANNING (method B)
  // ═══════════════════════════════════════════════════════════════

  /**
   * Handle file selection from the <input type="file">.
   * Validates type and size, shows preview, then decodes the QR.
   */
  const handleImageSelect = useCallback(async (e) => {
    const file = e.target.files?.[0];
    if (!file) return;

    // Reset state
    setUploadError('');
    setUploadPreview(null);

    // Validate file type
    if (!ALLOWED_IMAGE_TYPES.includes(file.type)) {
      setUploadError(`Invalid file type "${file.type}". Accepted: PNG, JPG, JPEG, WebP.`);
      if (fileInputRef.current) fileInputRef.current.value = '';
      return;
    }

    // Validate file size
    if (file.size > MAX_IMAGE_SIZE_BYTES) {
      setUploadError(`File too large (${(file.size / 1024 / 1024).toFixed(1)} MB). Maximum: ${MAX_IMAGE_SIZE_MB} MB.`);
      if (fileInputRef.current) fileInputRef.current.value = '';
      return;
    }

    // Generate preview
    const reader = new FileReader();
    reader.onload = () => setUploadPreview(reader.result);
    reader.readAsDataURL(file);

    // Decode QR from the image file (client-side only — never sent to backend)
    setUploadDecoding(true);
    try {
      const { Html5Qrcode } = await import('html5-qrcode');
      const html5Qr = new Html5Qrcode('qr-upload-decode-temp', /* verbose= */ false);
      const result = await html5Qr.scanFileV2(file, /* showImage= */ false);
      html5Qr.clear();

      const decoded = result?.decodedText?.trim() || '';

      if (!decoded) {
        setUploadError('No QR code found in the image. Please try another image.');
        return;
      }

      if (/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(decoded)) {
        setToken(decoded);
        toast.success('QR code decoded from image! Token populated — click "Scan Token" to proceed.');
      } else {
        setUploadError(`QR code found but contains unexpected data (not a valid UUID token). Decoded: "${decoded.substring(0, 40)}..."`);
      }
    } catch (err) {
      const msg = err?.message || String(err);
      if (msg.includes('No QR code') || msg.includes('NotFoundException')) {
        setUploadError('No QR code detected in this image. Make sure the QR code is clearly visible and try again.');
      } else {
        setUploadError(`Failed to decode QR image: ${msg}`);
      }
    } finally {
      setUploadDecoding(false);
    }
  }, []);

  /**
   * Remove the uploaded image and reset upload state.
   */
  const clearUpload = useCallback(() => {
    setUploadPreview(null);
    setUploadError('');
    setUploadDecoding(false);
    if (fileInputRef.current) fileInputRef.current.value = '';
  }, []);

  // ═══════════════════════════════════════════════════════════════
  // TOKEN VALIDATION (shared by all methods)
  // ═══════════════════════════════════════════════════════════════

  const handleScan = async () => {
    const cleaned = token.trim();
    if (!cleaned) {
      toast.error('Please enter or paste the QR token');
      return;
    }
    if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(cleaned)) {
      toast.error('Invalid token format — expected a UUID (e.g., 550e8400-e29b-...)');
      return;
    }

    setScanning(true);
    setResult(null);
    try {
      const endpoint = mode === 'critical' ? '/api/qr/scan/critical' : '/api/qr/scan/full';
      const res = await axiosInstance.post(endpoint, { token: cleaned });
      setResult(res.data);
      if (mode === 'critical') {
        toast.success(`Emergency access granted — ${res.data.recordCount || 0} critical record(s) returned`);
      } else {
        toast.success(`Patient identified: ${res.data.patientName}. Submit a break-glass request for full access.`);
      }
    } catch (err) {
      const msg = err.response?.data?.message || err.response?.data?.error || 'QR scan failed — token may be invalid or expired';
      toast.error(msg);
      setResult(null);
    } finally {
      setScanning(false);
    }
  };

  const handleReset = () => {
    setToken('');
    setResult(null);
    stopCamera();
    clearUpload();
  };

  // ═══════════════════════════════════════════════════════════════
  // RENDER
  // ═══════════════════════════════════════════════════════════════

  return (
    <div className="app-layout">
      <Sidebar />
      <main className="main-content">
        {/* Header */}
        <div className="page-header animate-fade-in">
          <h1 className="page-title" style={{
            backgroundImage: 'linear-gradient(135deg, #fc8181 0%, #f6ad55 100%)',
            WebkitBackgroundClip: 'text', backgroundClip: 'text', WebkitTextFillColor: 'transparent',
          }}>
            Emergency QR Scanner
          </h1>
          <p className="page-subtitle">
            Scan a patient's emergency QR code to access critical health information or initiate a break-glass request
          </p>
        </div>

        {/* Warning Banner */}
        <div className="alert alert-warning animate-fade-in" style={{ marginBottom: '20px' }}>
          <AlertTriangle size={16} />
          <div>
            <strong>Emergency Use Only</strong>
            <div style={{ fontSize: '0.8rem', marginTop: '4px' }}>
              Every QR scan is permanently recorded in the tamper-proof audit log with your identity.
              Logged in as <strong style={{ color: 'var(--accent-warning)' }}>{user?.fullName}</strong>.
            </div>
          </div>
        </div>

        <div className="card-grid card-grid-2 animate-fade-in" style={{ alignItems: 'start' }}>

          {/* ══════════════ LEFT COLUMN — INPUT CARD ══════════════ */}
          <div className="card">
            <div style={{ display: 'flex', alignItems: 'center', gap: '8px', marginBottom: '20px' }}>
              <QrCode size={20} style={{ color: 'var(--accent-danger)' }} />
              <h3 style={{ margin: 0 }}>Scan QR Token</h3>
            </div>

            {/* Mode Selector */}
            <div style={{ marginBottom: '16px' }}>
              <div style={{ fontSize: '0.78rem', color: 'var(--text-muted)', marginBottom: '8px', fontWeight: 600 }}>
                ACCESS MODE
              </div>
              <div style={{ display: 'flex', gap: '8px' }}>
                <button
                  className={`btn btn-sm ${mode === 'critical' ? '' : 'btn-ghost'}`}
                  onClick={() => { setMode('critical'); setResult(null); }}
                  style={mode === 'critical' ? {
                    background: 'linear-gradient(135deg, #f6ad55, #ed8936)',
                    color: '#fff', border: 'none',
                  } : {}}
                >
                  <Zap size={14} /> Critical Info (Instant)
                </button>
                <button
                  className={`btn btn-sm ${mode === 'full' ? '' : 'btn-ghost'}`}
                  onClick={() => { setMode('full'); setResult(null); }}
                  style={mode === 'full' ? {
                    background: 'linear-gradient(135deg, #fc8181, #e53e3e)',
                    color: '#fff', border: 'none',
                  } : {}}
                >
                  <Lock size={14} /> Full Access Request
                </button>
              </div>
            </div>

            {/* Mode Description */}
            <div style={{
              background: mode === 'critical' ? 'rgba(246,173,85,0.08)' : 'rgba(252,129,129,0.08)',
              border: `1px solid ${mode === 'critical' ? 'rgba(246,173,85,0.25)' : 'rgba(252,129,129,0.25)'}`,
              borderRadius: '10px', padding: '12px', marginBottom: '16px', fontSize: '0.8rem',
              color: 'var(--text-secondary)',
            }}>
              {mode === 'critical' ? (
                <>
                  <strong style={{ color: 'var(--accent-warning)' }}>Mode 1 — Instant Critical Info:</strong>{' '}
                  Returns the patient's GENERAL_CHECKUP records (blood group, allergies, emergency contacts)
                  immediately. No admin approval required. Access is audit-logged.
                </>
              ) : (
                <>
                  <strong style={{ color: 'var(--accent-danger)' }}>Mode 2 — Full Record Access:</strong>{' '}
                  Returns the patient's ID to pre-fill a break-glass request. Full access still requires
                  dual-admin approval. Use this for comprehensive emergency record access.
                </>
              )}
            </div>

            {/* ═══════ METHOD A: CAMERA SCANNER ═══════ */}
            <div style={{
              marginBottom: '12px', padding: '14px',
              background: 'rgba(104,211,145,0.04)',
              border: '1px solid rgba(104,211,145,0.2)',
              borderRadius: '12px',
            }}>
              <div style={{
                display: 'flex', alignItems: 'center', gap: '8px',
                marginBottom: '10px',
              }}>
                <Video size={16} style={{ color: 'var(--accent-success)' }} />
                <span style={{ fontSize: '0.78rem', fontWeight: 600, color: 'var(--text-muted)' }}>
                  OPTION 1 — CAMERA SCAN
                </span>
              </div>

              {!cameraActive ? (
                <button
                  id="btn-start-camera"
                  className="btn btn-full btn-sm"
                  onClick={startCamera}
                  disabled={cameraStarting}
                  style={{
                    background: cameraStarting
                      ? 'rgba(104,211,145,0.2)'
                      : 'linear-gradient(135deg, #68d391, #38a169)',
                    color: '#fff', border: 'none', marginBottom: cameraError ? '10px' : '0',
                  }}
                >
                  {cameraStarting
                    ? <><span className="spinner" /> Starting Camera...</>
                    : <><Camera size={15} /> Scan QR with Camera</>
                  }
                </button>
              ) : (
                <button
                  id="btn-stop-camera"
                  className="btn btn-full btn-sm btn-ghost"
                  onClick={stopCamera}
                  style={{
                    borderColor: 'rgba(252,129,129,0.4)',
                    color: 'var(--accent-danger)', marginBottom: '10px',
                  }}
                >
                  <CameraOff size={15} /> Stop Camera
                </button>
              )}

              {cameraError && (
                <div className="alert alert-danger animate-fade-in" style={{
                  fontSize: '0.78rem', padding: '10px 12px', marginBottom: '0',
                }}>
                  <AlertTriangle size={14} />
                  <span>{cameraError}</span>
                </div>
              )}

              <div
                id={scannerDivId}
                style={{
                  width: '100%', borderRadius: '10px', overflow: 'hidden',
                  display: cameraActive ? 'block' : 'none',
                  marginTop: cameraActive ? '10px' : '0',
                }}
              />

              {cameraActive && (
                <div style={{
                  fontSize: '0.72rem', color: 'var(--accent-success)',
                  textAlign: 'center', marginTop: '8px', fontWeight: 600,
                }}>
                  Point camera at patient's QR code...
                </div>
              )}
            </div>

            {/* ═══════ METHOD B: IMAGE UPLOAD ═══════ */}
            <div style={{
              marginBottom: '16px', padding: '14px',
              background: 'rgba(99,179,237,0.04)',
              border: '1px solid rgba(99,179,237,0.2)',
              borderRadius: '12px',
            }}>
              <div style={{
                display: 'flex', alignItems: 'center', gap: '8px',
                marginBottom: '10px',
              }}>
                <ImageIcon size={16} style={{ color: '#63b3ed' }} />
                <span style={{ fontSize: '0.78rem', fontWeight: 600, color: 'var(--text-muted)' }}>
                  OPTION 2 — UPLOAD QR IMAGE
                </span>
              </div>

              {/* Hidden file input */}
              <input
                ref={fileInputRef}
                type="file"
                accept=".png,.jpg,.jpeg,.webp"
                onChange={handleImageSelect}
                style={{ display: 'none' }}
                id="qr-image-upload"
              />

              {/* Hidden div for html5-qrcode file decoding (needs a DOM element) */}
              <div id="qr-upload-decode-temp" style={{ display: 'none' }} />

              {!uploadPreview ? (
                <button
                  className="btn btn-full btn-sm"
                  onClick={() => fileInputRef.current?.click()}
                  disabled={uploadDecoding}
                  style={{
                    background: uploadDecoding
                      ? 'rgba(99,179,237,0.2)'
                      : 'linear-gradient(135deg, #63b3ed, #3182ce)',
                    color: '#fff', border: 'none',
                    marginBottom: uploadError ? '10px' : '0',
                  }}
                >
                  {uploadDecoding
                    ? <><span className="spinner" /> Decoding QR...</>
                    : <><Upload size={15} /> Upload QR Image</>
                  }
                </button>
              ) : (
                /* Image preview + controls */
                <div style={{ marginBottom: uploadError ? '10px' : '0' }}>
                  <div style={{
                    position: 'relative', borderRadius: '10px', overflow: 'hidden',
                    border: '1px solid rgba(99,179,237,0.3)', marginBottom: '8px',
                  }}>
                    <img
                      src={uploadPreview}
                      alt="Uploaded QR code"
                      style={{
                        width: '100%', maxHeight: '200px',
                        objectFit: 'contain', display: 'block',
                        background: 'rgba(255,255,255,0.03)',
                      }}
                    />
                    {uploadDecoding && (
                      <div style={{
                        position: 'absolute', inset: 0,
                        display: 'flex', alignItems: 'center', justifyContent: 'center',
                        background: 'rgba(0,0,0,0.5)', borderRadius: '10px',
                      }}>
                        <span className="spinner" />
                        <span style={{ marginLeft: '8px', color: '#fff', fontSize: '0.8rem' }}>Decoding...</span>
                      </div>
                    )}
                  </div>
                  <div style={{ display: 'flex', gap: '8px' }}>
                    <button
                      className="btn btn-sm btn-ghost"
                      onClick={() => { clearUpload(); fileInputRef.current?.click(); }}
                      style={{
                        flex: 1, fontSize: '0.75rem',
                        borderColor: 'rgba(99,179,237,0.3)', color: '#63b3ed',
                      }}
                    >
                      <Upload size={13} /> Replace Image
                    </button>
                    <button
                      className="btn btn-sm btn-ghost"
                      onClick={clearUpload}
                      style={{
                        fontSize: '0.75rem',
                        borderColor: 'rgba(252,129,129,0.3)', color: 'var(--accent-danger)',
                      }}
                    >
                      <X size={13} /> Remove
                    </button>
                  </div>
                </div>
              )}

              {/* Upload error */}
              {uploadError && (
                <div className="alert alert-danger animate-fade-in" style={{
                  fontSize: '0.78rem', padding: '10px 12px', marginBottom: '0',
                }}>
                  <AlertTriangle size={14} />
                  <span>{uploadError}</span>
                </div>
              )}

              <div style={{ fontSize: '0.68rem', color: 'var(--text-muted)', marginTop: '6px' }}>
                Accepted: PNG, JPG, JPEG, WebP (max {MAX_IMAGE_SIZE_MB} MB). Processed locally — never uploaded to server.
              </div>
            </div>

            {/* ═══════ METHOD C: MANUAL TOKEN INPUT ═══════ */}
            <div style={{ marginBottom: '16px' }}>
              <label style={{
                display: 'block', fontSize: '0.78rem', color: 'var(--text-muted)',
                marginBottom: '6px', fontWeight: 600,
              }}>
                PATIENT QR TOKEN
                {(cameraActive || uploadDecoding) && (
                  <span style={{ fontWeight: 400 }}> (auto-filled on scan/upload)</span>
                )}
              </label>
              <input
                id="input-qr-token"
                type="text"
                className="form-control"
                placeholder="Paste UUID token, use camera, or upload image..."
                value={token}
                onChange={(e) => setToken(e.target.value)}
                onKeyDown={(e) => e.key === 'Enter' && handleScan()}
                style={{
                  fontFamily: 'monospace', fontSize: '0.85rem',
                  letterSpacing: '0.5px',
                  borderColor: token ? 'rgba(104,211,145,0.5)' : undefined,
                }}
                disabled={scanning}
              />
              <div style={{ fontSize: '0.7rem', color: 'var(--text-muted)', marginTop: '4px' }}>
                Format: xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx
              </div>
            </div>

            {/* Action Buttons */}
            <div style={{ display: 'flex', gap: '8px' }}>
              <button
                id="btn-scan-qr"
                className="btn"
                onClick={handleScan}
                disabled={scanning || !token.trim()}
                style={{
                  flex: 1,
                  background: scanning
                    ? 'rgba(252,129,129,0.3)'
                    : mode === 'critical'
                      ? 'linear-gradient(135deg, #f6ad55, #ed8936)'
                      : 'linear-gradient(135deg, #fc8181, #e53e3e)',
                  color: '#fff', border: 'none',
                }}
              >
                {scanning
                  ? <><span className="spinner" /> Scanning...</>
                  : <><Search size={16} /> Scan Token</>
                }
              </button>
              {(result || token) && (
                <button className="btn btn-ghost" onClick={handleReset}>
                  Clear
                </button>
              )}
            </div>
          </div>

          {/* ══════════════ RIGHT COLUMN — RESULTS ══════════════ */}
          <div style={{ display: 'flex', flexDirection: 'column', gap: '16px' }}>
            {!result && !scanning && (
              <div className="card" style={{ textAlign: 'center', padding: '48px 20px' }}>
                <div style={{ fontSize: '3rem', marginBottom: '12px', opacity: 0.4 }}>🔍</div>
                <div style={{ color: 'var(--text-muted)', fontSize: '0.875rem' }}>
                  Use the <strong>camera</strong>, <strong>upload an image</strong>, or <strong>paste a token</strong> manually,{' '}
                  then click <strong>Scan Token</strong> to access emergency information
                </div>
              </div>
            )}

            {scanning && (
              <div className="card" style={{ textAlign: 'center', padding: '48px 20px' }}>
                <div className="spinner" style={{ margin: '0 auto 16px' }} />
                <div style={{ color: 'var(--text-muted)' }}>Validating token and retrieving data...</div>
              </div>
            )}

            {/* CRITICAL INFO RESULT */}
            {result && result.mode === 'CRITICAL_INFO' && (
              <div className="card animate-fade-in" style={{ borderLeft: '3px solid var(--accent-warning)' }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: '8px', marginBottom: '16px' }}>
                  <Zap size={20} style={{ color: 'var(--accent-warning)' }} />
                  <h3 style={{ margin: 0, color: 'var(--accent-warning)' }}>Emergency Critical Info</h3>
                </div>

                <div style={{
                  background: 'rgba(246,173,85,0.08)', borderRadius: '10px',
                  padding: '14px', marginBottom: '16px',
                  border: '1px solid rgba(246,173,85,0.25)',
                }}>
                  <div style={{ fontSize: '0.75rem', color: 'var(--text-muted)', marginBottom: '4px' }}>PATIENT</div>
                  <div style={{ fontWeight: 700, fontSize: '1.1rem' }}>{result.patientName}</div>
                  <div style={{ fontSize: '0.8rem', color: 'var(--text-muted)', marginTop: '4px' }}>
                    <Clock size={12} style={{ verticalAlign: 'middle' }} /> Scanned at: {new Date(result.scannedAt).toLocaleString()}
                  </div>
                </div>

                <div className="alert alert-danger" style={{ fontSize: '0.78rem', marginBottom: '16px' }}>
                  <Shield size={14} />
                  <span>{result.warning}</span>
                </div>

                <div style={{ fontSize: '0.78rem', color: 'var(--text-muted)', marginBottom: '8px', fontWeight: 600 }}>
                  CRITICAL RECORDS ({result.recordCount || 0})
                </div>
                {result.criticalRecords && result.criticalRecords.length > 0 ? (
                  <div style={{ display: 'flex', flexDirection: 'column', gap: '10px' }}>
                    {result.criticalRecords.map((r, i) => (
                      <div key={r.id || i} className="record-card">
                        <div className="record-card-header">
                          <span className="record-title">{r.title}</span>
                          <span className="badge badge-blue">{(r.category || '').replace(/_/g, ' ')}</span>
                        </div>
                        {r.content && (
                          <div style={{
                            marginTop: '8px', color: 'var(--text-secondary)',
                            fontSize: '0.85rem', lineHeight: '1.7',
                            whiteSpace: 'pre-wrap',
                          }}>
                            {r.content}
                          </div>
                        )}
                        <div className="record-meta">
                          {r.uploadTimestamp ? new Date(r.uploadTimestamp).toLocaleString() : 'Unknown date'}
                        </div>
                      </div>
                    ))}
                  </div>
                ) : (
                  <div className="alert" style={{ background: 'rgba(255,255,255,0.03)', fontSize: '0.82rem' }}>
                    <FileText size={14} />
                    <span>{result.note || 'No GENERAL_CHECKUP records found for this patient.'}</span>
                  </div>
                )}
              </div>
            )}

            {/* FULL ACCESS RESULT */}
            {result && result.mode === 'FULL_ACCESS_REQUEST' && (
              <div className="card animate-fade-in" style={{ borderLeft: '3px solid var(--accent-danger)' }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: '8px', marginBottom: '16px' }}>
                  <Lock size={20} style={{ color: 'var(--accent-danger)' }} />
                  <h3 style={{ margin: 0, color: 'var(--accent-danger)' }}>Full Access — Break-Glass Required</h3>
                </div>

                <div style={{
                  background: 'rgba(252,129,129,0.08)', borderRadius: '10px',
                  padding: '14px', marginBottom: '16px',
                  border: '1px solid rgba(252,129,129,0.25)',
                }}>
                  <div style={{ fontSize: '0.75rem', color: 'var(--text-muted)', marginBottom: '4px' }}>PATIENT IDENTIFIED</div>
                  <div style={{ fontWeight: 700, fontSize: '1.1rem' }}>{result.patientName}</div>
                  <div style={{
                    marginTop: '8px', background: 'rgba(0,0,0,0.2)',
                    borderRadius: '6px', padding: '8px 12px',
                    fontFamily: 'monospace', fontSize: '0.85rem',
                    color: 'var(--accent-primary)',
                  }}>
                    Patient ID: {result.patientId}
                  </div>
                </div>

                <div className="alert alert-danger" style={{ fontSize: '0.78rem', marginBottom: '12px' }}>
                  <Shield size={14} />
                  <span>{result.warning}</span>
                </div>
                <div className="alert" style={{
                  background: 'rgba(255,255,255,0.03)',
                  border: '1px solid var(--border-glass)', fontSize: '0.82rem',
                }}>
                  <ArrowRight size={14} />
                  <span>{result.instruction}</span>
                </div>

                <div style={{ marginTop: '12px', fontSize: '0.75rem', color: 'var(--text-muted)' }}>
                  <Clock size={12} style={{ verticalAlign: 'middle' }} /> Scanned at: {new Date(result.scannedAt).toLocaleString()}
                </div>
              </div>
            )}
          </div>
        </div>
      </main>
    </div>
  );
}
