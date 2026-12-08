import axios from 'axios';

/**
 * axiosInstance — configured Axios HTTP client with JWT interceptor.
 *
 * All API requests in the app use this instance instead of raw axios.
 * It automatically:
 *   1. Sets the base URL to the Spring Boot backend
 *   2. Attaches the JWT token to every request Authorization header
 *   3. Handles 401 Unauthorized by redirecting to login
 */
const axiosInstance = axios.create({
  baseURL: 'http://localhost:8080',
  headers: {
    'Content-Type': 'application/json',
  },
  timeout: 30000, // 30 second timeout
});

/**
 * Request Interceptor — runs before every API call.
 * Reads the JWT from localStorage and adds it to the Authorization header.
 *
 * The Spring Boot JwtAuthenticationFilter reads this header to authenticate
 * the request on the server side.
 */
axiosInstance.interceptors.request.use(
  (config) => {
    const token = localStorage.getItem('medivault_token');
    if (token) {
      config.headers.Authorization = `Bearer ${token}`;
    }
    return config;
  },
  (error) => Promise.reject(error)
);

/**
 * Response Interceptor — runs on every response.
 * If the server returns 401 Unauthorized (expired/invalid token),
 * clear auth state and redirect to login.
 */
axiosInstance.interceptors.response.use(
  (response) => response,
  (error) => {
    if (error.response?.status === 401) {
      // Token expired or invalid — force re-login
      localStorage.removeItem('medivault_user');
      localStorage.removeItem('medivault_token');
      window.location.href = '/login';
    }
    return Promise.reject(error);
  }
);

export default axiosInstance;
