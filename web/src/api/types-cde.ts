/** Kiểu dữ liệu cho module buổi tập, thanh toán và check-in. */

import type { UserRole } from './types'

// ------------------------------------------------------------ buổi tập PT

export type SessionStatus =
  | 'PENDING_TRAINER' | 'REJECTED' | 'SCHEDULED'
  | 'COMPLETED' | 'NO_SHOW' | 'CANCELLED'

export interface PtSession {
  id: number
  memberId: number
  memberName: string
  trainerId: number
  trainerName: string
  registrationId: number
  scheduledStart: string
  scheduledEnd: string
  actualStart: string | null
  actualEnd: string | null
  roomName: string | null
  status: SessionStatus
  rejectReason: string | null
  /** Hai mốc xác nhận — buổi chỉ hoàn thành khi CẢ HAI đều có giá trị. */
  trainerConfirmedAt: string | null
  memberConfirmedAt: string | null
  autoConfirmed: boolean
  noShowBy: string | null
  cancelledBy: string | null
  cancelReason: string | null
  note: string | null
}

// ------------------------------------------------------------ sổ cái

export type LedgerEntryType = 'GRANT' | 'CONSUME' | 'EXPIRE'

export interface LedgerEntry {
  id: number
  entryType: LedgerEntryType
  /** Dương là cộng buổi, âm là trừ buổi. */
  delta: number
  balanceAfter: number
  sourceType: string
  sourceId: number | null
  reason: string | null
  createdAt: string
}

export interface SoCai {
  registrationId: number
  soDuHienTai: number
  /** Tổng cộng dồn có khớp số dư cuối không. Sai lệch nghĩa là có bút toán hỏng. */
  batBienConDung: boolean
  lichSu: LedgerEntry[]
}

// ------------------------------------------------------------ thanh toán

export type InvoiceStatus =
  | 'UNPAID' | 'PARTIALLY_PAID' | 'PAID'

export type PaymentMethod =
  | 'CASH' | 'BANK_TRANSFER' | 'CARD_POS' | 'E_WALLET'

export interface Invoice {
  id: number
  invoiceNo: string
  memberId: number
  memberName: string
  memberCode: string
  registrationId: number
  registrationCode: string
  description: string | null
  totalAmount: number
  paidAmount: number
  balanceDue: number
  status: InvoiceStatus
  issuedAt: string
  dueDate: string | null
}

export interface Payment {
  id: number
  paymentNo: string
  invoiceId: number
  method: PaymentMethod
  amount: number
  status: string
  cashShiftId: number | null
  paidAt: string | null
}

export interface CashShift {
  id: number
  employeeId: number
  employeeName: string
  openedAt: string
  closedAt: string | null
  openingBalance: number
  /** Số hệ thống tính ra: tiền đầu ca + tổng mọi khoản thu trong ca (mọi hình thức). */
  expectedCash: number | null
  /** Tổng số tiền lễ tân thực nhận được (mọi hình thức). */
  countedCash: number | null
  /** Âm là thiếu tiền so với sổ. */
  difference: number | null
  differenceReason: string | null
  status: 'OPEN' | 'CLOSED' | 'DISCREPANCY'
}

/** Tiền đầu ca do hệ thống tính; lễ tân không sửa được. */
export interface TienDauCa {
  openingBalance: number
  /**
   * CA_DAU_TIEN: chưa có ca nào đóng; NOI_TIEP_CA_TRUOC: nối tiếp tổng thu thực nhận của ca
   * gần nhất; KE_TOAN_DA_NHAN: kế toán đã nhận tiền của ca gần nhất nên về 0.
   */
  source: 'CA_DAU_TIEN' | 'NOI_TIEP_CA_TRUOC' | 'KE_TOAN_DA_NHAN'
}

// ------------------------------------------------------------ check-in

export interface CheckInResult {
  id: number
  memberId: number
  memberCode: string
  memberName: string
  photoKey: string | null
  result: string
  choPhepVao: boolean
  /** Câu hiển thị to trên màn hình quầy. */
  thongBao: string
  registrationCode: string | null
  endDate: string | null
  soNgayConLai: number | null
  incidentNote: string | null
  checkedInAt: string
}

/** Xem trước tình trạng hội viên — chưa ghi lượt check-in nào. */
export interface CheckInPreview {
  memberId: number
  memberCode: string
  memberName: string
  photoKey: string | null
  result: string
  choPhepVao: boolean
  thongBao: string
  registrationCode: string | null
  endDate: string | null
  soNgayConLai: number | null
}

// ------------------------------------------------------------ tra cứu

export interface MemberSearchResult {
  memberId: number
  memberCode: string
  fullName: string
  phone: string
  photoKey: string | null
}

export interface MemberPhotoResponse {
  memberId: number
  memberCode: string
  fullName: string
  photoKey: string
  photoUrl: string
}

export type Gender = 'MALE' | 'FEMALE' | 'OTHER'

export type MemberGoal = 'LOSE_FAT' | 'GAIN_MUSCLE' | 'ENDURANCE' | 'HEALTH'

export type MemberSource = 'WALK_IN' | 'HOTLINE' | 'WEB_FORM' | 'REFERRAL' | 'APP_SELF'

/** Hồ sơ đầy đủ hội viên — dùng để nạp sẵn form sửa tại quầy. Không có field để sửa SĐT. */
export interface MemberProfile {
  memberId: number
  memberCode: string
  phone: string
  fullName: string
  gender: Gender | null
  birthday: string | null
  nationalId: string | null
  email: string | null
  address: string | null
  emergencyContactName: string | null
  emergencyContactPhone: string | null
  healthNote: string | null
  goal: MemberGoal | null
  source: MemberSource | null
}

/** Body sửa hồ sơ hội viên — khớp UpdateMemberProfileRequest ở backend, không có phone. */
export interface UpdateMemberProfileInput {
  fullName?: string
  gender?: Gender
  birthday?: string
  nationalId?: string
  email?: string
  address?: string
  emergencyContactName?: string
  emergencyContactPhone?: string
  healthNote?: string
  goal?: MemberGoal
  source?: MemberSource
}

export interface Trainer {
  id: number
  employeeCode: string
  fullName: string
  level: string | null
  bio: string | null
  ratingAvg: number | null
  ratingCount: number | null
}

/** Nhân sự rút gọn để hiển thị trong danh sách chọn (vd. chọn Sale phụ trách khi tạo Lead). */
export interface EmployeeBrief {
  id: number
  employeeCode: string
  fullName: string
}

// ------------------------------------------------------------ Tài chính nâng cao (E3, E4, E5)

// E3: Doanh thu theo tháng
export interface RevenueReport {
  month: number
  year: number
  totalRevenue: number
  /** Khóa là tên PaymentMethod (CASH, BANK_TRANSFER, ...) */
  revenueByMethod: Record<string, number>
}

// E4: Bảng lương
export type PayrollStatus = 'DRAFT' | 'APPROVED' | 'PAID'

export interface PayrollItem {
  id: number
  employeeId: number
  employeeCode: string
  employeeName: string
  department: string
  position: string | null
  baseSalary: number
  ptSessionsCount: number
  ptCommission: number
  salesContractsCount: number
  salesCommission: number
  bonusAmount: number
  deductionAmount: number
  netSalary: number
  note: string | null
}

export interface PayrollRun {
  id: number
  payrollCode: string
  periodMonth: number
  periodYear: number
  totalBaseSalary: number
  totalCommission: number
  totalBonus: number
  totalDeduction: number
  totalNetSalary: number
  status: PayrollStatus
  createdByName: string | null
  approvedByName: string | null
  approvedAt: string | null
  paidByName: string | null
  paidAt: string | null
  note: string | null
  hasManualEdits: boolean
  items: PayrollItem[]
}

// E5: Chi phí & Lợi nhuận
export type ExpenseCategory =
  | 'RENT'
  | 'UTILITIES'
  | 'EQUIPMENT_MAINTENANCE'
  | 'SUPPLIES'
  | 'MARKETING'
  | 'OTHER'

export interface Expense {
  id: number
  expenseNo: string
  category: ExpenseCategory
  title: string
  amount: number
  spentAt: string
  spentByName: string | null
  paymentMethod: PaymentMethod
  note: string | null
  createdAt: string
}

// E6: Đối soát tiền theo ca — Kế toán xác nhận đã nhận đủ tiền của từng ca lễ tân

export interface PaymentLine {
  id: number
  paymentNo: string
  method: PaymentMethod
  amount: number
  memberName: string
  registrationCode: string
  packageName: string
  invoiceNo: string
  receivedByName: string | null
  paidAt: string
}

export interface CaDoiSoat {
  shiftId: number
  employeeId: number
  employeeCode: string
  employeeName: string
  openedAt: string
  closedAt: string
  /** Kết quả lễ tân tự đối soát tổng thu: CLOSED = khớp, DISCREPANCY = lệch. */
  shiftStatus: 'CLOSED' | 'DISCREPANCY'
  openingBalance: number
  expectedCash: number | null
  countedCash: number | null
  difference: number | null
  differenceReason: string | null
  /** Tổng mọi khoản thu trong ca (mọi hình thức), không gồm tiền đầu ca. */
  totalCollected: number
  paymentCount: number
  byMethod: { method: PaymentMethod; amount: number; count: number }[]
  /** Thu theo từng gói tập trong ca. */
  byPackage: { packageName: string; amount: number; count: number }[]
  /** Tổng Kế toán đã nhận của ca (cộng mọi lần nhận). */
  totalReceived: number
  /** Còn phải nhận = totalCollected - totalReceived. */
  outstanding: number
  /** UNCONFIRMED = chưa nhận lần nào · SHORT = đã nhận nhưng còn thiếu · FULL = đã nhận đủ. */
  receiptStatus: 'UNCONFIRMED' | 'SHORT' | 'FULL'
  /** Đã nhận ĐỦ (ca nhận thiếu vẫn là false). */
  confirmed: boolean
  confirmedAt: string | null
  confirmedByName: string | null
  /** Mọi lần Kế toán nhận tiền của ca, cũ trước mới sau. */
  receipts: CaReceipt[]
}

/** Một lần Kế toán nhận tiền của ca; có lý do khi lần đó nhận xong mà ca vẫn còn thiếu. */
export interface CaReceipt {
  id: number
  amount: number
  outstandingAfter: number
  reason: string | null
  receivedByName: string
  receivedAt: string
}

export interface ProfitLossReport {
  month: number
  year: number
  revenue: number
  operatingExpenses: number
  salaryExpenses: number
  totalExpenses: number
  netProfit: number
  expensesByCategory: Record<string, number>
}

// ------------------------------------------------------------ Bán hàng & CRM (Phân đoạn F)

export type LeadSource = 'WALK_IN' | 'HOTLINE' | 'WEB_FORM' | 'REFERRAL' | 'APP_SELF'

export type LeadStage = 'NEW' | 'CONTACTED' | 'TRIAL_BOOKED' | 'TRIAL_DONE' | 'WON' | 'LOST'

export type LostReason = 'PRICE' | 'LOCATION' | 'COMPETITOR' | 'NOT_READY' | 'NO_RESPONSE'

export interface Lead {
  id: number
  personId: number
  fullName: string
  phone: string
  email: string | null
  source: LeadSource
  interestedMembershipId: number | null
  interestedMembershipName: string | null
  interestedMembershipCode: string | null
  interestedMembershipPrice: number | null
  assignedToId: number | null
  assignedToName: string | null
  assignedToCode: string | null
  createdById: number | null
  createdByName: string | null
  createdByRole: string | null
  stage: LeadStage
  lostReason: LostReason | null
  lastContactAt: string | null
  lastContactNote: string | null
  nextFollowUp: string | null
  createdAt: string
}

export interface AppUserLead {
  personId: number
  fullName: string
  phone: string
  email: string | null
  registeredAt: string
  daysSinceRegistration: number
}

export interface FunnelStats {
  totalLeads: number
  stageCounts: Record<string, number>
  lostReasonCounts: Record<string, number>
  conversionRate: number
}

// ------------------------------------------------------------ phản hồi & thiết bị (H)

export type EquipmentStatus = 'ACTIVE' | 'NEEDS_REPAIR' | 'UNDER_REPAIR' | 'RETIRED'

export interface Equipment {
  id: number
  name: string
  roomName: string | null
  /** Số lượng cái của loại/khu thiết bị này; trạng thái áp dụng chung cho cả dòng. */
  quantity: number
  status: EquipmentStatus
  note: string | null
}

export type FeedbackType = 'TRAINER' | 'FACILITY' | 'HYGIENE' | 'SERVICE' | 'GENERAL'

export type FeedbackStatus = 'OPEN' | 'IN_PROGRESS' | 'WAITING_PARTS' | 'RESOLVED' | 'CLOSED'

export interface Feedback {
  id: number
  memberId: number
  memberName: string
  feedbackType: FeedbackType
  trainerId: number | null
  trainerName: string | null
  equipmentId: number | null
  equipmentName: string | null
  rating: number | null
  description: string
  status: FeedbackStatus
  urgent: boolean
  repairCost: number | null
  resolutionNote: string | null
  resolvedByName: string | null
  resolvedAt: string | null
  createdAt: string
}

// ------------------------------------------------------------ Quản trị (Admin)

/** 4 vai trò Admin tạo được tài khoản thay — KHÔNG bao gồm ADMIN/MEMBER. */
export type EmployeeRole = 'TRAINER' | 'SALE' | 'RECEPTIONIST' | 'ACCOUNTANT'

/** MANAGEMENT chỉ xuất hiện ở nhân sự Admin — không tạo được qua màn quản lý nhân viên. */
export type Department = 'TRAINING' | 'SALES' | 'FRONT_DESK' | 'ACCOUNTING' | 'MANAGEMENT'

/** Chỉ áp dụng cho vai trò TRAINER — quyết định PT có xuất hiện ở màn chọn PT hay không. */
export type TrainerLevel = 'JUNIOR' | 'SENIOR' | 'MASTER'

export interface EmployeeAccount {
  employeeId: number
  userId: number
  employeeCode: string
  username: string
  fullName: string
  role: EmployeeRole
  department: Department
  /** Chỉ có trong response TẠO tài khoản — không xem lại được sau khi rời trang. */
  tempPassword: string
}

export interface EmployeeSummary {
  id: number
  employeeCode: string
  fullName: string
  phone: string
  email: string | null
  department: Department
  position: string | null
  startDate: string
  baseSalary: number
}

/** Kết quả đặt lại mật khẩu — áp dụng cho mọi vai trò, không chỉ 4 vai trò nhân sự. */
export interface ResetPasswordResult {
  userId: number
  username: string
  fullName: string
  role: UserRole
  /** Chỉ có trong response NÀY — không xem lại được sau khi rời trang. */
  tempPassword: string
}

export interface AdminMembersOverview {
  activeCount: number
  newThisMonthCount: number
  expiringSoonCount: number
  frozenCount: number
}

export interface AdminExpenseLine {
  category: ExpenseCategory
  amount: number
}

/** Doanh thu & chi phí của tháng `month`/`year`; công nợ luôn tính tại thời điểm hiện tại. */
export interface AdminRevenueOverview {
  month: number
  year: number
  revenue: number
  /** Chi phí vận hành đã ghi sổ trong tháng, không gồm lương. */
  operatingExpenses: number
  expensesByCategory: AdminExpenseLine[]
  /** Bảng lương đã duyệt/đã trả của tháng; chưa có thì lấy khoản chi nhóm lương. */
  salaryCost: number
  totalCost: number
  /** Doanh thu trừ tổng chi phí. */
  balance: number
}

export interface AdminOperationsToday {
  checkInsToday: number
  deniedToday: number
  openCashShifts: number
  openFeedbacksCount: number
  equipmentNeedsRepairCount: number
  draftPayrollRunsCount: number
}

/** Lễ tân đóng ca với tiền đếm được lệch sổ (`difference` âm = thiếu). */
export interface AdminReceptionistShortfall {
  shiftId: number
  employeeCode: string
  employeeName: string
  openedAt: string
  closedAt: string
  expected: number
  counted: number
  difference: number
  reason: string | null
}

/** Một lần Kế toán nhận tiền của ca mà còn thiếu. */
export interface AdminAccountantShortfall {
  receiptId: number
  shiftId: number
  receptionistCode: string
  receptionistName: string
  shiftClosedAt: string
  accountantName: string
  receivedAt: string
  received: number
  outstandingAfter: number
  reason: string | null
  /** false = sau đó đã nhận bổ sung đủ. */
  stillOutstanding: boolean
}

export interface AdminCashShiftIssues {
  receptionist: AdminReceptionistShortfall[]
  accountant: AdminAccountantShortfall[]
}

/** Lợi nhuận một tháng của năm đang xem; tháng chưa tới thì 3 số tiền là null. */
export interface AdminMonthlyProfit {
  month: number
  revenue: number | null
  totalCost: number | null
  profit: number | null
}

export interface AdminDashboard {
  membersOverview: AdminMembersOverview
  revenueOverview: AdminRevenueOverview
  operationsToday: AdminOperationsToday
  cashShiftIssues: AdminCashShiftIssues
  monthlyProfit: AdminMonthlyProfit[]
}



// ------------------------------------------------------------ báo cáo check-in (Admin)

export interface AdminCheckInDeniedItem {
  id: number
  checkedInAt: string
  memberId: number
  memberCode: string
  memberName: string
  /** Mã DENIED_* — đổi sang nhãn bằng tenKetQuaCheckIn(). */
  result: string
  incidentNote: string | null
  handledByName: string | null
  handledByRole: string | null
}

export interface AdminCheckInReport {
  from: string
  to: string
  totalCount: number
  allowedCount: number
  deniedCount: number
  deniedByResult: { result: string; count: number }[]
  deniedItems: AdminCheckInDeniedItem[]
  deniedItemsTruncated: boolean
}
