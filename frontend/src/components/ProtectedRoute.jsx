import { Navigate } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';

/**
 * ProtectedRoute — guards routes that require authentication and a specific role.
 *
 * Usage:
 *   <ProtectedRoute allowedRoles={['PATIENT']}>
 *     <PatientDashboard />
 *   </ProtectedRoute>
 *
 * If not authenticated → redirect to /login
 * If wrong role → redirect to their appropriate dashboard
 */
export default function ProtectedRoute({ children, allowedRoles }) {
  const { isAuthenticated, user } = useAuth();

  // Not logged in — send to login page
  if (!isAuthenticated) {
    return <Navigate to="/login" replace />;
  }

  // Wrong role — redirect to appropriate dashboard
  if (allowedRoles && !allowedRoles.includes(user.role)) {
    if (user.role === 'PATIENT') return <Navigate to="/patient" replace />;
    if (user.role === 'DOCTOR') return <Navigate to="/doctor" replace />;
    if (user.role === 'HOSPITAL_ADMIN') return <Navigate to="/admin" replace />;
    return <Navigate to="/login" replace />;
  }

  return children;
}
