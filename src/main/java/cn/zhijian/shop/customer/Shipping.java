package cn.zhijian.shop.customer;

public record Shipping(String recipient, String phone, String address) {
    public Shipping {
        recipient = recipient == null ? "" : recipient.strip();
        phone = phone == null ? "" : phone.strip();
        address = address == null ? "" : address.strip();
    }

    String validationError() {
        if (recipient.isBlank() || recipient.length() > 80) {
            return "请填写收货人姓名，最多 80 个字符。";
        }
        if (phone.length() > 32 || !phone.matches("[+0-9() -]+") || !phone.replaceAll("[^0-9]", "").matches("[0-9]{7,15}")) {
            return "请填写包含 7 至 15 位数字的联系电话。";
        }
        if (address.isBlank() || address.length() > 300) {
            return "请填写详细收货地址，最多 300 个字符。";
        }
        return null;
    }
}
