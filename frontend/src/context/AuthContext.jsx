import React, { createContext, useContext, useState, useEffect } from 'react';

/**
 * AuthContext — global authentication state for the React app.
 *
 * Provides:
 *   - user: { userId, username, fullName, role, token }
 *   - login(userData): stores auth state + JWT in localStorage
 *   - logout(): clears auth state + localStorage
 *   - isAuthenticated: boolean
 *
 * Why localStorage for JWT?
 *   - Simpler than cookies for SPA + REST API setup
 *   - In production: consider httpOnly cookies to prevent XSS attacks
 *   - The token is also sent in every API request header by axiosInstance.js
 */
const AuthContext = createContext(null);

export function AuthProvider({ children }) {
  // Initialize from localStorage so the user stays logged in on refresh
  const [user, setUser] = useState(() => {
    const stored = localStorage.getItem('medivault_user');
    return stored ? JSON.parse(stored) : null;
  });

  // Login: store user data and JWT token
  const login = (userData) => {
    const userObj = {
      userId: userData.userId,
      username: userData.username,
      fullName: userData.fullName,
      role: userData.role,
      token: userData.token,
    };
    setUser(userObj);
    localStorage.setItem('medivault_user', JSON.stringify(userObj));
    localStorage.setItem('medivault_token', userData.token);
  };

  // Logout: clear everything
  const logout = () => {
    setUser(null);
    localStorage.removeItem('medivault_user');
    localStorage.removeItem('medivault_token');
  };

  return (
    <AuthContext.Provider value={{
      user,
      login,
      logout,
      isAuthenticated: !!user,
    }}>
      {children}
    </AuthContext.Provider>
  );
}

// Custom hook for consuming auth context
export function useAuth() {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error('useAuth must be used within an AuthProvider');
  }
  return context;
}
