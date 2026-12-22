import React from 'react';
import { matchPath } from 'react-router-dom';
import WorkOutlineIcon from '@mui/icons-material/WorkOutline';
import AssignmentOutlinedIcon from '@mui/icons-material/AssignmentOutlined';
import EventNoteOutlinedIcon from '@mui/icons-material/EventNoteOutlined';
import LocalOfferOutlinedIcon from '@mui/icons-material/LocalOfferOutlined';
import BusinessOutlinedIcon from '@mui/icons-material/BusinessOutlined';
import FactCheckOutlinedIcon from '@mui/icons-material/FactCheckOutlined';
import GroupAddOutlinedIcon from '@mui/icons-material/GroupAddOutlined';
import ApartmentOutlinedIcon from '@mui/icons-material/ApartmentOutlined';
import HistoryOutlinedIcon from '@mui/icons-material/HistoryOutlined';
import SendOutlinedIcon from '@mui/icons-material/SendOutlined';
import PersonOutlineIcon from '@mui/icons-material/PersonOutline';
import DescriptionOutlinedIcon from '@mui/icons-material/DescriptionOutlined';

/**
 * Sidebar menu per role. Labels, paths and role conditions are the ones the former top
 * navigation used; `match` lists the routes that keep the item highlighted.
 */
export function navItemsForRole(role) {
  const isCandidate = role === 'CANDIDATE';
  const isEmployer = role === 'HR_ADMIN' || role === 'RECRUITER';
  const items = [];

  if (role !== 'SYS_ADMIN') {
    items.push({ label: 'Việc làm', to: '/', icon: <WorkOutlineIcon />, match: ['/', '/jobs/:id'] });
  }

  if (isEmployer) {
    items.push(
      { label: 'Quản lý tin tuyển dụng', to: '/employer/jobs', icon: <AssignmentOutlinedIcon />, match: ['/employer/jobs/*'] },
      { label: 'Lịch phỏng vấn', to: '/employer/interviews', icon: <EventNoteOutlinedIcon />, match: ['/employer/interviews/*'] },
      { label: 'Thư mời nhận việc', to: '/employer/offers', icon: <LocalOfferOutlinedIcon />, match: ['/employer/offers/*'] },
      { label: 'Doanh nghiệp', to: '/company/profile', icon: <BusinessOutlinedIcon />, match: ['/company/profile'] },
    );
  }

  if (role === 'HR_ADMIN') {
    items.push({ label: 'Duyệt tin tuyển dụng', to: '/admin/jobs/approval', icon: <FactCheckOutlinedIcon />, match: ['/admin/jobs/approval'] });
  }

  if (role === 'SYS_ADMIN') {
    items.push(
      { label: 'Quản lý doanh nghiệp', to: '/admin/tenants', icon: <ApartmentOutlinedIcon />, match: ['/admin/tenants'] },
      { label: 'Nhật ký hệ thống', to: '/admin/audit-logs', icon: <HistoryOutlinedIcon />, match: ['/admin/audit-logs'] },
    );
  }

  if (role === 'HR_ADMIN') {
    items.push({ label: 'Quản lý nhà tuyển dụng', to: '/admin/recruiters', icon: <GroupAddOutlinedIcon />, match: ['/admin/recruiters'] });
  }

  if (isCandidate) {
    items.push(
      { label: 'Việc làm đã ứng tuyển', to: '/candidate/applications', icon: <SendOutlinedIcon />, match: ['/candidate/applications'] },
      { label: 'Lịch phỏng vấn', to: '/candidate/interviews', icon: <EventNoteOutlinedIcon />, match: ['/candidate/interviews'] },
      { label: 'Thư mời nhận việc', to: '/candidate/offers', icon: <LocalOfferOutlinedIcon />, match: ['/candidate/offers'] },
      { label: 'Hồ sơ cá nhân', to: '/candidate/profile', icon: <PersonOutlineIcon />, match: ['/candidate/profile'] },
      { label: 'CV của tôi', to: '/candidate/cvs', icon: <DescriptionOutlinedIcon />, match: ['/candidate/cvs'] },
    );
  }

  return items;
}

export function isNavItemActive(item, pathname) {
  return item.match.some((pattern) => matchPath({ path: pattern, end: true }, pathname));
}

// Top bar title per route, most specific first.
const TITLES = [
  ['/jobs/:id', 'Chi tiết việc làm'],
  ['/employer/jobs/new', 'Tạo tin tuyển dụng'],
  ['/employer/jobs/:id/edit', 'Chỉnh sửa tin tuyển dụng'],
  ['/employer/jobs/:jobId/ats', 'Quy trình tuyển dụng'],
  ['/employer/jobs', 'Quản lý tin tuyển dụng'],
  ['/employer/interviews/schedule', 'Lên lịch phỏng vấn'],
  ['/employer/interviews', 'Lịch phỏng vấn'],
  ['/employer/offers/new', 'Tạo lời mời nhận việc'],
  ['/employer/offers/:offerId/edit', 'Chỉnh sửa lời mời nhận việc'],
  ['/employer/offers', 'Lời mời nhận việc'],
  ['/admin/jobs/approval', 'Duyệt tin tuyển dụng'],
  ['/admin/recruiters', 'Quản lý nhà tuyển dụng'],
  ['/admin/tenants', 'Quản lý doanh nghiệp'],
  ['/admin/audit-logs', 'Nhật ký hệ thống'],
  ['/candidate/applications', 'Hồ sơ đã nộp'],
  ['/candidate/interviews', 'Lịch phỏng vấn'],
  ['/candidate/offers', 'Lời mời nhận được'],
  ['/candidate/profile', 'Hồ sơ cá nhân'],
  ['/candidate/cvs', 'CV của tôi'],
  ['/company/profile', 'Doanh nghiệp'],
  ['/notifications', 'Thông báo'],
  ['/', 'Việc làm'],
];

export function titleForPath(pathname) {
  const found = TITLES.find(([pattern]) => matchPath({ path: pattern, end: true }, pathname));
  return found ? found[1] : 'RMS Portal';
}

// Routes rendered without the app shell (full-screen centered card).
export const AUTH_PATHS = ['/login', '/register', '/verify-email', '/forgot-password', '/invite/accept'];
