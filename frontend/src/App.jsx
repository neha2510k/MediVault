import { BrowserRouter, Routes, Route, Navigate } from 'react-router-dom';
import { Toaster } from 'react-hot-toast';
import { AuthProvider } from './context/AuthContext';
import ProtectedRoute from './components/ProtectedRoute';

// Auth Pages
import LoginPage from './pages/LoginPage';
import RegisterPage from './pages/RegisterPage';

// Patient Pages
import PatientDashboard from './pages/patient/PatientDashboard';
import UploadRecord from './pages/patient/UploadRecord';
import ManageConsents from './pages/patient/ManageConsents';
import PatientRecords from './pages/patient/PatientRecords';
import EmergencyQR from './pages/patient/EmergencyQR';

// Doctor Pages
import DoctorDashboard from './pages/doctor/DoctorDashboard';
import QrScanner from './pages/doctor/QrScanner';

// Admin Pages
import AdminDashboard from './pages/admin/AdminDashboard';

/**
 * App — root component with React Router setup.
 *
 * Routes are role-protected via ProtectedRoute.
 * If a user tries to access the wrong role's page, they are redirected.
 *
 * Toast notifications are configured globally here.
 */
export default function App() {
  return (
    <AuthProvider>
      <BrowserRouter>
        <Toaster
          position="top-right"
          toastOptions={{
            duration: 4000,
            style: {
              background: '#1a2035',
              color: '#e2e8f0',
              border: '1px solid rgba(255,255,255,0.1)',
              borderRadius: '12px',
              fontFamily: 'Inter, sans-serif',
              fontSize: '0.875rem',
            },
            success: {
              iconTheme: { primary: '#68d391', secondary: '#1a2035' },
            },
            error: {
              iconTheme: { primary: '#fc8181', secondary: '#1a2035' },
            },
          }}
        />

        <Routes>
          {/* Public routes */}
          <Route path="/login" element={<LoginPage />} />
          <Route path="/register" element={<RegisterPage />} />

          {/* Patient routes */}
          <Route path="/patient" element={
            <ProtectedRoute allowedRoles={['PATIENT']}>
              <PatientDashboard />
            </ProtectedRoute>
          } />
          <Route path="/patient/records" element={
            <ProtectedRoute allowedRoles={['PATIENT']}>
              <PatientRecords />
            </ProtectedRoute>
          } />
          <Route path="/patient/upload" element={
            <ProtectedRoute allowedRoles={['PATIENT']}>
              <UploadRecord />
            </ProtectedRoute>
          } />
          <Route path="/patient/consents" element={
            <ProtectedRoute allowedRoles={['PATIENT']}>
              <ManageConsents />
            </ProtectedRoute>
          } />
          <Route path="/patient/qr" element={
            <ProtectedRoute allowedRoles={['PATIENT']}>
              <EmergencyQR />
            </ProtectedRoute>
          } />

          {/* Doctor routes */}
          <Route path="/doctor" element={
            <ProtectedRoute allowedRoles={['DOCTOR']}>
              <DoctorDashboard />
            </ProtectedRoute>
          } />
          <Route path="/doctor/records" element={
            <ProtectedRoute allowedRoles={['DOCTOR']}>
              <DoctorDashboard />
            </ProtectedRoute>
          } />
          <Route path="/doctor/consents" element={
            <ProtectedRoute allowedRoles={['DOCTOR']}>
              <DoctorDashboard />
            </ProtectedRoute>
          } />
          <Route path="/doctor/qr-scanner" element={
            <ProtectedRoute allowedRoles={['DOCTOR', 'HOSPITAL_ADMIN']}>
              <QrScanner />
            </ProtectedRoute>
          } />

          {/* Admin routes */}
          <Route path="/admin" element={
            <ProtectedRoute allowedRoles={['HOSPITAL_ADMIN']}>
              <AdminDashboard />
            </ProtectedRoute>
          } />
          <Route path="/admin/users" element={
            <ProtectedRoute allowedRoles={['HOSPITAL_ADMIN']}>
              <AdminDashboard />
            </ProtectedRoute>
          } />
          <Route path="/admin/audit" element={
            <ProtectedRoute allowedRoles={['HOSPITAL_ADMIN']}>
              <AdminDashboard />
            </ProtectedRoute>
          } />
          <Route path="/admin/breakglass" element={
            <ProtectedRoute allowedRoles={['HOSPITAL_ADMIN']}>
              <AdminDashboard />
            </ProtectedRoute>
          } />
          <Route path="/admin/qr-scanner" element={
            <ProtectedRoute allowedRoles={['HOSPITAL_ADMIN', 'DOCTOR']}>
              <QrScanner />
            </ProtectedRoute>
          } />

          {/* Default redirect */}
          <Route path="/" element={<Navigate to="/login" replace />} />
          <Route path="*" element={<Navigate to="/login" replace />} />
        </Routes>
      </BrowserRouter>
    </AuthProvider>
  );
}
