import React, { useState, useEffect } from 'react';
import {
  Typography,
  Paper,
  Table,
  TableHead,
  TableRow,
  TableCell,
  TableBody,
  TableContainer,
  Button,
  Chip,
  Stack,
  Box,
  Card,
  CircularProgress,
  Alert,
  Dialog,
  DialogTitle,
  DialogContent,
  DialogActions,
  Divider,
  Tab,
  Tabs,
} from '@mui/material';
import { Link as RouterLink } from 'react-router-dom';
import AddIcon from '@mui/icons-material/Add';
import SendIcon from '@mui/icons-material/Send';
import CheckCircleIcon from '@mui/icons-material/CheckCircle';
import CancelIcon from '@mui/icons-material/Cancel';
import { offerApi } from '../../api/offerApi';
import { atsApi } from '../../api/atsApi';
import { jobApi } from '../../api/jobApi';
import { companyApi } from '../../api/companyApi';
import { useAuth } from '../../context/AuthContext';
import AppSnackbar from '../../components/common/AppSnackbar';
import JobCompanyHeader from '../../components/job/JobCompanyHeader';
import { daysFromToday, deadlineText, formatDate, formatRelative, formatSalary } from '../../utils/jobFormat';

const STATUS = {
  DRAFT: { label: 'Bản nháp', color: 'default' },
  SENT: { label: 'Chờ phản hồi', color: 'primary' },
  ACCEPTED: { label: 'Đã nhận lời', color: 'success' },
  DECLINED: { label: 'Đã từ chối', color: 'error' },
  EXPIRED: { label: 'Hết hạn', color: 'warning' },
  WITHDRAWN: { label: 'Đã thu hồi', color: 'default' },
};

const EMPLOYER_TABS = [
  { value: 'all', label: 'Tất cả', statuses: null },
  { value: 'DRAFT', label: 'Bản nháp', statuses: ['DRAFT'] },
  { value: 'SENT', label: 'Chờ phản hồi', statuses: ['SENT'] },
  { value: 'ACCEPTED', label: 'Đã nhận lời', statuses: ['ACCEPTED'] },
  { value: 'closed', label: 'Đã đóng', statuses: ['DECLINED', 'EXPIRED', 'WITHDRAWN'] },
];

const statusChip = (status) => {
  const view = STATUS[status] || { label: status, color: 'default' };
  return <Chip label={view.label} color={view.color} size="small" />;
};

/** Fetches each distinct id once, mapping failures to null. */
async function fetchDistinct(ids, load) {
  const unique = [...new Set(ids.filter(Boolean))];
  const entries = await Promise.all(unique.map(async (id) => {
    try {
      return [id, await load(id)];
    } catch {
      return [id, null];
    }
  }));
  return new Map(entries);
}

/** Employer rows: candidate and job come from the ATS application behind each offer. */
async function enrichForEmployer(items) {
  const applications = await fetchDistinct(items.map((item) => item.applicationId), async (id) => {
    const response = await atsApi.getApplication(id);
    return response?.data || response?.application || response;
  });
  const jobs = await fetchDistinct([...applications.values()].map((app) => app?.jobId), (id) => jobApi.getJobById(id));
  return items.map((item) => {
    const application = applications.get(item.applicationId);
    return {
      ...item,
      candidateName: application?.candidateName || application?.candidate?.fullName || item.candidateName,
      candidateEmail: application?.candidateEmail || application?.candidate?.email || item.candidateEmail,
      jobTitle: jobs.get(application?.jobId)?.title,
    };
  });
}

/** Candidate cards: job and company come from the candidate's own applications. */
async function enrichForCandidate(items) {
  const data = await atsApi.getCandidateApplications(0, 50).catch(() => []);
  const applications = new Map((Array.isArray(data) ? data : data?.content || []).map((app) => [app.id, app]));
  const jobs = await fetchDistinct(items.map((item) => applications.get(item.applicationId)?.jobId), (id) => jobApi.getJobById(id));
  const brands = await fetchDistinct(items.map((item) => item.tenantId), (id) => companyApi.getBrandByTenant(id));
  return items.map((item) => {
    const job = jobs.get(applications.get(item.applicationId)?.jobId);
    return {
      ...item,
      jobId: job?.id,
      jobTitle: job?.title,
      companyName: brands.get(item.tenantId)?.name || job?.companyName,
    };
  });
}

function OfferFact({ label, value, emphasis }) {
  return (
    <Box>
      <Typography variant="caption" color="text.secondary">{label}</Typography>
      <Typography variant="body2" fontWeight={emphasis ? 700 : 600} color={emphasis ? 'primary.main' : 'text.primary'}>
        {value}
      </Typography>
    </Box>
  );
}

function CandidateOfferCard({ offer, acceptanceBlocked, onRespond }) {
  const pending = offer.status === 'SENT';
  const daysLeft = daysFromToday(offer.expiryDate);
  return (
    <Card sx={{ overflowWrap: 'anywhere', p: { xs: 2, sm: 2.5 }, borderRadius: 2, border: '1px solid', borderColor: pending ? 'primary.light' : 'divider' }}>
      <Stack direction={{ xs: 'column', sm: 'row' }} justifyContent="space-between" gap={1.5}>
        <JobCompanyHeader job={{ tenantId: offer.tenantId, companyName: offer.companyName }}>
          <Typography variant="caption" color="text.secondary">Thư mời nhận việc</Typography>
          <Typography
            variant="subtitle1"
            fontWeight={700}
            color="text.primary"
            {...(offer.jobId ? { component: RouterLink, to: `/jobs/${offer.jobId}` } : {})}
            sx={{ textDecoration: 'none', display: 'block' }}
          >
            {offer.jobTitle || 'Vị trí đã ứng tuyển'}
          </Typography>
        </JobCompanyHeader>
        <Box sx={{ flexShrink: 0 }}>{statusChip(offer.status)}</Box>
      </Stack>

      <Box sx={{
        display: 'grid', gridTemplateColumns: { xs: '1fr', sm: 'repeat(3, minmax(0, 1fr))' },
        gap: { xs: 1, sm: 2 }, mt: 2,
      }}>
        <OfferFact label="Mức lương đề xuất" value={`${formatSalary(offer.proposedSalary, offer.currency)} / tháng`} emphasis />
        <OfferFact label="Ngày bắt đầu" value={offer.startDate ? formatDate(offer.startDate) : 'Thoả thuận'} />
        <OfferFact
          label="Hạn phản hồi"
          value={offer.expiryDate ? `${formatDate(offer.expiryDate)}${pending ? ` (${deadlineText(offer.expiryDate).toLowerCase()})` : ''}` : 'Chưa đặt'}
        />
      </Box>

      {offer.notes && (
        <Box sx={{ mt: 2, p: 1.5, borderRadius: 1.5, bgcolor: 'grey.50' }}>
          <Typography variant="caption" color="text.secondary">Lời nhắn từ nhà tuyển dụng</Typography>
          <Typography variant="body2" sx={{ whiteSpace: 'pre-line', mt: 0.25 }}>{offer.notes}</Typography>
        </Box>
      )}

      {pending && (
        <>
          <Divider sx={{ my: 2 }} />
          <Stack direction={{ xs: 'column', sm: 'row' }} justifyContent="space-between" alignItems={{ sm: 'center' }} gap={1.5}>
            <Typography variant="body2" color={daysLeft != null && daysLeft <= 2 ? 'warning.main' : 'text.secondary'}>
              {acceptanceBlocked
                ? 'Bạn đã nhận lời mời làm việc khác của doanh nghiệp này.'
                : daysLeft != null && daysLeft >= 0
                ? `Vui lòng phản hồi trong ${daysLeft === 0 ? 'hôm nay' : `${daysLeft} ngày tới`}.`
                : 'Thư mời đã quá hạn phản hồi.'}
            </Typography>
            <Stack direction="row" spacing={1} sx={{
              flexShrink: 0, '& > button': { flex: { xs: 1, sm: '0 0 auto' }, whiteSpace: 'nowrap' },
            }}>
              <Button variant="outlined" color="inherit" startIcon={<CancelIcon />} onClick={() => onRespond(offer, 'decline')}>
                Từ chối
              </Button>
              <Button variant="contained" color="success" disabled={acceptanceBlocked} startIcon={<CheckCircleIcon />} onClick={() => onRespond(offer, 'accept')}>
                Nhận lời
              </Button>
            </Stack>
          </Stack>
        </>
      )}
      {!pending && offer.respondedAt && (
        <Typography variant="caption" color="text.secondary" sx={{ display: 'block', mt: 2 }}>
          Bạn đã phản hồi {formatRelative(offer.respondedAt).toLowerCase()}.
        </Typography>
      )}
    </Card>
  );
}

export default function OfferListPage() {
  const { hasRole } = useAuth();
  const isEmployer = hasRole(['HR_ADMIN', 'RECRUITER']);

  const [offers, setOffers] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const [tab, setTab] = useState('all');
  const [toast, setToast] = useState({ open: false, severity: 'success', message: '' });
  const [sendDialogOffer, setSendDialogOffer] = useState(null);
  const [sendingOffer, setSendingOffer] = useState(false);
  const [response, setResponse] = useState(null); // { offer, action: 'accept' | 'decline' }
  const [responding, setResponding] = useState(false);
  const closeToast = () => setToast((current) => ({ ...current, open: false }));
  const showToast = (message, severity = 'success') => setToast({ open: true, severity, message });

  const fetchOffers = async () => {
    setLoading(true);
    setError(null);
    try {
      const data = await offerApi.getOffers();
      const items = Array.isArray(data) ? data : data?.content || [];
      const enriched = isEmployer ? await enrichForEmployer(items) : await enrichForCandidate(items);
      setOffers(enriched.sort((a, b) => String(b.updatedAt || b.createdAt || '').localeCompare(String(a.updatedAt || a.createdAt || ''))));
    } catch (err) {
      setError(err.message || 'Không thể tải danh sách thư mời nhận việc.');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    fetchOffers();
  }, []);

  const handleSendOffer = async () => {
    if (!sendDialogOffer) return;
    setSendingOffer(true);
    try {
      await offerApi.sendOffer(sendDialogOffer.id);
      setSendDialogOffer(null);
      showToast(`Đã gửi thư mời đến ${sendDialogOffer.candidateEmail || 'ứng viên'}.`);
      await fetchOffers();
    } catch (err) {
      showToast(err.message || 'Không thể gửi thư mời nhận việc.', 'error');
    } finally {
      setSendingOffer(false);
    }
  };

  const acceptedTenants = new Set(offers.filter((offer) => offer.status === 'ACCEPTED').map((offer) => offer.tenantId));

  const handleRespond = async () => {
    if (!response) return;
    const accepting = response.action === 'accept';
    setResponding(true);
    try {
      if (accepting) {
        await offerApi.acceptOffer(response.offer.id);
        setOffers(current => current.map(item => item.id === response.offer.id ? { ...item, status: 'ACCEPTED' } : item));
      } else {
        await offerApi.declineOffer(response.offer.id);
      }
      setResponse(null);
      showToast(accepting ? 'Bạn đã nhận lời mời làm việc. Chúc mừng bạn!' : 'Bạn đã từ chối thư mời nhận việc.');
      await fetchOffers();
    } catch (err) {
      if (accepting && err.status === 409) {
        setResponse(null);
        await fetchOffers();
      }
      showToast(err.message || (accepting ? 'Không thể nhận lời mời làm việc.' : 'Không thể từ chối thư mời.'), 'error');
    } finally {
      setResponding(false);
    }
  };

  const currentTab = EMPLOYER_TABS.find((item) => item.value === tab) || EMPLOYER_TABS[0];
  const inTab = (item, tabDef) => !tabDef.statuses || tabDef.statuses.includes(item.status);
  const visibleOffers = isEmployer ? offers.filter((item) => inTab(item, currentTab)) : offers;

  return (
    <Box sx={{ width: '100%', minWidth: 0 }}>
      <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1.5}
        justifyContent="space-between" alignItems={{ xs: 'flex-start', sm: 'center' }} sx={{ mb: 2 }}>
        <div>
          <Typography variant="h5" fontWeight={700}>
            Thư mời nhận việc
          </Typography>
          <Typography variant="body2" color="text.secondary">
            {isEmployer ? 'Soạn, gửi và theo dõi phản hồi của ứng viên.' : 'Các thư mời bạn nhận được từ nhà tuyển dụng.'}
          </Typography>
        </div>
        {isEmployer && (
          <Button
            component={RouterLink}
            to="/employer/offers/new"
            variant="contained"
            startIcon={<AddIcon />}
          >
            Soạn thư mời
          </Button>
        )}
      </Stack>

      {error && (
        <Alert severity="error" sx={{ mb: 3 }}>
          {error}
        </Alert>
      )}

      {loading ? (
        <Box sx={{ display: 'flex', justifyContent: 'center', py: 6 }}>
          <CircularProgress />
        </Box>
      ) : offers.length === 0 ? (
        <Paper sx={{ p: 6, textAlign: 'center', borderRadius: 2 }}>
          <Typography color="text.secondary">
            {isEmployer ? 'Chưa có thư mời nhận việc nào.' : 'Bạn chưa nhận được thư mời nhận việc nào.'}
          </Typography>
        </Paper>
      ) : !isEmployer ? (
        <Stack spacing={1.5}>
          {offers.map((offer) => (
            <CandidateOfferCard
              key={offer.id}
              offer={offer}
              acceptanceBlocked={acceptedTenants.has(offer.tenantId)}
              onRespond={(item, action) => setResponse({ offer: item, action })}
            />
          ))}
        </Stack>
      ) : (
        <>
          <Tabs value={tab} variant="scrollable" scrollButtons="auto" onChange={(_, value) => setTab(value)} sx={{ mb: 2, borderBottom: 1, borderColor: 'divider' }}>
            {EMPLOYER_TABS.map((item) => (
              <Tab
                key={item.value}
                value={item.value}
                label={`${item.label} (${offers.filter((offer) => inTab(offer, item)).length})`}
                sx={{ textTransform: 'none', fontWeight: 600 }}
              />
            ))}
          </Tabs>
          <Paper elevation={2} sx={{ borderRadius: 2, overflow: 'hidden' }}>
            <TableContainer>
              <Table>
                <TableHead>
                  <TableRow>
                    <TableCell sx={{ fontWeight: 700 }}>Ứng viên</TableCell>
                    <TableCell sx={{ fontWeight: 700 }}>Vị trí</TableCell>
                    <TableCell sx={{ fontWeight: 700 }}>Lương đề xuất</TableCell>
                    <TableCell sx={{ fontWeight: 700 }}>Ngày bắt đầu</TableCell>
                    <TableCell sx={{ fontWeight: 700 }}>Hạn phản hồi</TableCell>
                    <TableCell sx={{ fontWeight: 700 }}>Trạng thái</TableCell>
                    <TableCell sx={{ fontWeight: 700 }} align="right" />
                  </TableRow>
                </TableHead>
                <TableBody>
                  {visibleOffers.map((item) => (
                    <TableRow key={item.id} hover>
                      <TableCell>
                        <Typography variant="subtitle2" fontWeight={600}>
                          {item.candidateName || 'Ứng viên'}
                        </Typography>
                        {item.candidateEmail && (
                          <Typography variant="caption" color="text.secondary">{item.candidateEmail}</Typography>
                        )}
                      </TableCell>
                      <TableCell>
                        <Typography variant="body2">{item.jobTitle || '—'}</Typography>
                      </TableCell>
                      <TableCell>
                        <Typography variant="body2" fontWeight={700} color="primary.main" noWrap>
                          {formatSalary(item.proposedSalary, item.currency)}
                        </Typography>
                      </TableCell>
                      <TableCell>{item.startDate ? formatDate(item.startDate) : 'Thoả thuận'}</TableCell>
                      <TableCell>
                        <Typography variant="body2">{item.expiryDate ? formatDate(item.expiryDate) : '—'}</Typography>
                        {item.status === 'SENT' && item.expiryDate && (
                          <Typography variant="caption" color="text.secondary">{deadlineText(item.expiryDate)}</Typography>
                        )}
                      </TableCell>
                      <TableCell>
                        {statusChip(item.status)}
                        {(item.updatedAt || item.createdAt) && (
                          <Typography variant="caption" color="text.secondary" sx={{ display: 'block', mt: 0.5 }}>
                            {formatRelative(item.updatedAt || item.createdAt)}
                          </Typography>
                        )}
                      </TableCell>
                      <TableCell align="right">
                        {item.status === 'DRAFT' && (
                          <Stack direction="row" spacing={1} justifyContent="flex-end">
                            <Button size="small" variant="outlined" component={RouterLink} to={`/employer/offers/${item.id}/edit`}>
                              Chỉnh sửa
                            </Button>
                            <Button
                              size="small"
                              variant="contained"
                              startIcon={<SendIcon />}
                              onClick={() => setSendDialogOffer(item)}
                            >
                              Gửi
                            </Button>
                          </Stack>
                        )}
                      </TableCell>
                    </TableRow>
                  ))}
                  {visibleOffers.length === 0 && (
                    <TableRow>
                      <TableCell colSpan={7} align="center" sx={{ py: 4, color: 'text.secondary' }}>
                        Không có thư mời nào ở mục này.
                      </TableCell>
                    </TableRow>
                  )}
                </TableBody>
              </Table>
            </TableContainer>
          </Paper>
        </>
      )}

      <Dialog
        open={Boolean(sendDialogOffer)}
        onClose={() => !sendingOffer && setSendDialogOffer(null)}
        maxWidth="sm"
        fullWidth
      >
        <DialogTitle>Gửi thư mời nhận việc?</DialogTitle>
        <DialogContent>
          <Typography>
            Thư mời{sendDialogOffer?.jobTitle ? ` cho vị trí ${sendDialogOffer.jobTitle}` : ''} sẽ được gửi qua email đến
            {sendDialogOffer?.candidateName ? ` ${sendDialogOffer.candidateName}` : ' ứng viên'}
            {sendDialogOffer?.candidateEmail ? ` (${sendDialogOffer.candidateEmail})` : ''}. Sau khi gửi, bạn không thể
            chỉnh sửa thư mời này.
          </Typography>
        </DialogContent>
        <DialogActions sx={{ px: 3, pb: 2 }}>
          <Button onClick={() => setSendDialogOffer(null)} disabled={sendingOffer}>Huỷ</Button>
          <Button onClick={handleSendOffer} variant="contained" startIcon={<SendIcon />} disabled={sendingOffer}>
            {sendingOffer ? 'Đang gửi…' : 'Gửi thư mời'}
          </Button>
        </DialogActions>
      </Dialog>

      <Dialog open={Boolean(response)} onClose={() => !responding && setResponse(null)} maxWidth="xs" fullWidth>
        <DialogTitle>{response?.action === 'accept' ? 'Nhận lời mời làm việc?' : 'Từ chối thư mời?'}</DialogTitle>
        <DialogContent>
          <Typography>
            {response?.action === 'accept'
              ? `Bạn xác nhận nhận lời làm việc${response?.offer.jobTitle ? ` ở vị trí ${response.offer.jobTitle}` : ''}${response?.offer.companyName ? ` tại ${response.offer.companyName}` : ''}. Sau khi xác nhận, bạn sẽ không thể nhận lời mời khác của cùng doanh nghiệp.`
              : 'Nhà tuyển dụng sẽ được thông báo rằng bạn không nhận lời. Bạn không thể thay đổi quyết định sau khi từ chối.'}
          </Typography>
        </DialogContent>
        <DialogActions sx={{ px: 3, pb: 2 }}>
          <Button onClick={() => setResponse(null)} disabled={responding}>Quay lại</Button>
          <Button
            onClick={handleRespond}
            variant="contained"
            color={response?.action === 'accept' ? 'success' : 'error'}
            disabled={responding}
          >
            {responding ? 'Đang xử lý…' : response?.action === 'accept' ? 'Nhận lời' : 'Từ chối'}
          </Button>
        </DialogActions>
      </Dialog>

      <AppSnackbar
        open={toast.open}
        severity={toast.severity}
        message={toast.message}
        onClose={closeToast}
      />
    </Box>
  );
}
