import { Col, Form, Input, InputNumber, Row, Select } from 'antd';
import { COURSE_STATUS_OPTIONS } from './courseFormat';

const COURSE_ID_PATTERN = /^[A-Za-z0-9_.-]+$/;

const COURSE_RULES = {
  courseId: [
    { required: true, whitespace: true, message: 'Nhập mã môn học.' },
    { max: 50, message: 'Mã môn học tối đa 50 ký tự.' },
    { pattern: COURSE_ID_PATTERN, message: 'Mã môn chỉ gồm chữ, số, dấu chấm, gạch ngang, gạch dưới.' },
  ],
  courseName: [
    { required: true, whitespace: true, message: 'Nhập tên môn học.' },
    { max: 200, message: 'Tên môn học tối đa 200 ký tự.' },
  ],
  credits: [{ type: 'integer', min: 1, max: 10, message: 'Số tín chỉ từ 1 đến 10.' }],
};


/**
 * The course form in two groups: general information, then the syllabus.
 * Used by the add dialog and by the edit tab of the course drawer.
 */
export default function CourseFields({ withId = false, idRules = [] }) {
  return (
    <>
      <fieldset className="admin-form-group">
        <legend>Thông tin chung</legend>
        <Row gutter={16}>
          <Col xs={24} md={8}>
            {withId ? (
              <Form.Item name="courseId" label="Mã môn học" rules={[...COURSE_RULES.courseId, ...idRules]}>
                <Input placeholder="PRJ301" maxLength={50} />
              </Form.Item>
            ) : (
              <Form.Item name="courseId" label="Mã môn học">
                <Input disabled />
              </Form.Item>
            )}
          </Col>
          <Col xs={24} md={16}>
            <Form.Item name="courseName" label="Tên môn học" rules={COURSE_RULES.courseName}>
              <Input placeholder="Java Web Application" maxLength={200} />
            </Form.Item>
          </Col>
          <Col xs={12} md={8}>
            <Form.Item name="credits" label="Số tín chỉ" rules={COURSE_RULES.credits}>
              <InputNumber min={1} max={10} precision={0} style={{ width: '100%' }} />
            </Form.Item>
          </Col>
          <Col xs={12} md={8}>
            <Form.Item name="status" label="Trạng thái">
              <Select options={COURSE_STATUS_OPTIONS} />
            </Form.Item>
          </Col>
        </Row>
      </fieldset>
      <fieldset className="admin-form-group">
        <legend>Syllabus</legend>
        <Form.Item
          name="description"
          label="Syllabus chính thức"
          extra="Nội dung nhà trường cung cấp. Bắt buộc trước khi tải học liệu. Đổi syllabus sẽ tạo lại hướng dẫn học của môn."
        >
          <Input.TextArea rows={8} maxLength={20000} showCount />
        </Form.Item>
      </fieldset>
    </>
  );
}
