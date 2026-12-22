import React, { useState } from 'react';
import {
  Typography,
  TextField,
  Button,
  Box,
  Alert,
  Stack,
  Link,
  FormControl,
  FormLabel,
  RadioGroup,
  FormControlLabel,
  Radio,
  Checkbox,
} from '@mui/material';
import { useNavigate, Link as RouterLink } from 'react-router-dom';
import AuthCard from '../../components/common/AuthCard';
import { useAuth } from '../../context/AuthContext';

// Must match the @Pattern on RegisterRequest.password in iam-service.
const PASSWORD_PATTERN = /^(?=.*[A-Za-z])(?=.*\d)(?=.*[@$!%*#?&])[A-Za-z\d@$!%*#?&]{8,}$/;
const PASSWORD_RULE =
  'Mật khẩu phải có tối thiểu 8 ký tự, gồm chữ cái, chữ số và ít nhất một ký tự đặc biệt trong @$!%*#?&. Không dùng dấu cách, chữ có dấu hoặc ký tự khác.';

const FIELD_LABELS = {
  email: 'Email',
  password: 'Mật khẩu',
  fullName: 'Họ và tên',
  companyName: 'Tên công ty',
  contactEmail: 'Email liên hệ doanh nghiệp',
  taxCode: 'Mã số thuế',
  role: 'Loại tài khoản',
  privacyAccepted: 'Chính sách bảo mật',
};

function describeError(err) {
  if (err.details?.length) {
    return err.details
      .map((d) => (d.field === 'password' ? PASSWORD_RULE : `${FIELD_LABELS[d.field] || d.field}: ${d.issue}`))
      .join(' ');
  }
  return err.message || 'Đăng ký thất bại. Vui lòng thử lại.';
}

export default function RegisterPage() {
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [fullName, setFullName] = useState('');
  const [companyName, setCompanyName] = useState('');
  const [contactEmail, setContactEmail] = useState('');
  const [taxCode, setTaxCode] = useState('');
  const [privacyAccepted, setPrivacyAccepted] = useState(true);
  const [role, setRole] = useState('CANDIDATE'); // CANDIDATE or HR_ADMIN
  const [error, setError] = useState(null);
  const [registered, setRegistered] = useState(false);
  const [loading, setLoading] = useState(false);
  const { register } = useAuth();
  const navigate = useNavigate();

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (!privacyAccepted) {
      setError('Bạn cần đồng ý với Chính sách bảo mật để tiếp tục.');
      return;
    }
    if (!PASSWORD_PATTERN.test(password)) {
      setError(PASSWORD_RULE);
      return;
    }
    if (role === 'HR_ADMIN' && (!companyName.trim() || !contactEmail.trim() || !taxCode.trim())) {
      setError('Vui lòng nhập tên doanh nghiệp, email liên hệ và mã số thuế.');
      return;
    }

    setError(null);
    setLoading(true);
    try {
      await register({
        email: email.trim(),
        password,
        fullName: fullName.trim(),
        role,
        companyName: role === 'HR_ADMIN' ? companyName.trim() : undefined,
        contactEmail: role === 'HR_ADMIN' ? contactEmail.trim() : undefined,
        taxCode: role === 'HR_ADMIN' ? taxCode.trim() : undefined,
        privacyAccepted: Boolean(privacyAccepted),
      });
      setRegistered(true);
    } catch (err) {
      setError(describeError(err));
    } finally {
      setLoading(false);
    }
  };

  return (
    <AuthCard maxWidth={520}>
        <Typography variant="h5" align="center" fontWeight={700} gutterBottom>
          Tạo tài khoản mới
        </Typography>
        <Typography variant="body2" color="text.secondary" align="center" sx={{ mb: 3 }}>
          Tham gia hệ thống tuyển dụng hiện đại
        </Typography>

        {registered ? (
          <Box sx={{ textAlign: 'center', py: 2 }}>
            <Alert severity="success" sx={{ mb: 3, textAlign: 'left' }}>
              <Typography variant="subtitle2" fontWeight={700} gutterBottom>
                Đăng ký tài khoản thành công!
              </Typography>
              {role === 'HR_ADMIN'
                ? 'Yêu cầu đăng ký doanh nghiệp đang chờ SYS_ADMIN duyệt. Bạn có thể đăng nhập sau khi được phê duyệt.'
                : 'Bạn có thể đăng nhập bằng email và mật khẩu vừa đăng ký.'}
            </Alert>
            <Stack spacing={2}>
              <Button
                variant="contained"
                component={RouterLink}
                to="/login"
                fullWidth
              >
                Về trang Đăng nhập
              </Button>
            </Stack>
          </Box>
        ) : (
          <>
            {error && (
              <Alert severity="error" sx={{ mb: 3 }}>
                {error}
              </Alert>
            )}

            <Box component="form" onSubmit={handleSubmit}>
              <Stack spacing={2.5}>
                <TextField
                  label="Họ và tên"
                  required
                  fullWidth
                  value={fullName}
                  onChange={(e) => setFullName(e.target.value)}
                  placeholder="Nguyễn Văn A"
                />
                <TextField
                  label="Email"
                  type="email"
                  required
                  fullWidth
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  placeholder="example@rms.local"
                />
                <TextField
                  label="Mật khẩu"
                  type="password"
                  required
                  fullWidth
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  helperText="Tối thiểu 8 ký tự, bao gồm chữ cái, chữ số và ký tự đặc biệt (@$!%*#?&)"
                />

                <FormControl component="fieldset">
                  <FormLabel component="legend" sx={{ fontWeight: 600, fontSize: '0.9rem' }}>
                    Loại tài khoản
                  </FormLabel>
                  <RadioGroup
                    row
                    value={role}
                    onChange={(e) => setRole(e.target.value)}
                  >
                    <FormControlLabel
                      value="CANDIDATE"
                      control={<Radio />}
                      label="Ứng viên"
                    />
                    <FormControlLabel
                      value="HR_ADMIN"
                      control={<Radio />}
                      label="Quản lý HR (HR Admin)"
                    />
                  </RadioGroup>
                  <Typography variant="caption" color="text.secondary" sx={{ mt: 0.5 }}>
                    * Nhà tuyển dụng (Recruiter) tham gia qua thư mời từ Quản lý HR
                  </Typography>
                </FormControl>

                {role === 'HR_ADMIN' && (
                  <TextField
                    label="Tên công ty / Doanh nghiệp"
                    required
                    fullWidth
                    value={companyName}
                    onChange={(e) => setCompanyName(e.target.value)}
                    placeholder="Ví dụ: Công ty TNHH Giải Pháp Phần Mềm"
                    helperText="Doanh nghiệp sẽ được tạo sau khi SYS_ADMIN duyệt"
                  />
                )}
                {role === 'HR_ADMIN' && (
                  <>
                    <TextField label="Email liên hệ doanh nghiệp" type="email" required fullWidth value={contactEmail} onChange={(e) => setContactEmail(e.target.value)} />
                    <TextField label="Mã số thuế" required fullWidth value={taxCode} onChange={(e) => setTaxCode(e.target.value)} />
                  </>
                )}

                <FormControlLabel
                  control={
                    <Checkbox
                      checked={privacyAccepted}
                      onChange={(e) => setPrivacyAccepted(e.target.checked)}
                      color="primary"
                    />
                  }
                  label={
                    <Typography variant="body2">
                      Tôi đồng ý với <b>Chính sách bảo mật</b> và Điều khoản sử dụng của RMS
                    </Typography>
                  }
                />

                <Button
                  type="submit"
                  variant="contained"
                  size="large"
                  fullWidth
                  disabled={loading}
                  sx={{ mt: 1, py: 1.2, fontWeight: 600 }}
                >
                  {loading ? 'Đang tạo tài khoản...' : 'Đăng ký'}
                </Button>
              </Stack>
            </Box>

            <Box sx={{ mt: 3, textAlign: 'center' }}>
              <Link component={RouterLink} to="/login" variant="body2">
                Đã có tài khoản? Đăng nhập ngay
              </Link>
            </Box>
          </>
        )}
      </AuthCard>
  );
}
