import axios from 'axios'
import { ElMessage } from 'element-plus'
import router from '../router'

const request = axios.create({
  baseURL: '',
  timeout: 30000
})

// 请求拦截器
request.interceptors.request.use(
  (config) => {
    const token = localStorage.getItem('token')
    if (token) {
      config.headers['Authorization'] = `Bearer ${token}`
    }
    return config
  },
  (error) => {
    return Promise.reject(error)
  }
)

// 响应拦截器
request.interceptors.response.use(
  (response) => {
    // M15: blob 响应返回 data 属性（Blob 对象），调用方可直接处理
    if (response.config?.responseType === 'blob') {
      return response.data
    }
    return response.data
  },
  async (error) => {
    if (error.response) {
      // M15: 若错误响应是 blob，先解析为 JSON 以读取错误信息
      let respData = error.response.data
      if (respData instanceof Blob) {
        try {
          respData = JSON.parse(await respData.text())
        } catch {
          respData = { error: '服务器返回了无法解析的错误信息' }
        }
      }
      switch (error.response.status) {
        case 400:
          // 业务页面会展示该错误；这里归一化后直接返回，避免同一请求弹出两次提示。
          return Promise.reject(new Error(respData?.error || '请求处理失败'))
        case 401:
          ElMessage.error('请先登录')
          localStorage.removeItem('token')
          router.push('/login')
          break
        case 403:
          ElMessage.error('没有权限')
          break
        case 404:
          ElMessage.error('请求的资源不存在')
          break
        case 500:
          ElMessage.error('服务器错误')
          break
        default:
          ElMessage.error(respData?.error || '请求失败')
      }
    } else {
      ElMessage.error('网络错误，请检查网络连接')
    }
    return Promise.reject(error)
  }
)

export default request
