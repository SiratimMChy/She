package com.example.she;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ListView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import java.util.ArrayList;
import java.util.List;

public class SafetyTips extends Fragment {

    public SafetyTips() {

    }

    public static class TipItem {
        String title;
        String description;

        public TipItem(String title, String description) {
            this.title = title;
            this.description = description;
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_safety_tips, container, false);

        ListView listView = view.findViewById(R.id.list_safety_tips);

        List<TipItem> guideList = new ArrayList<>();

        // National Emergency Helplines
        guideList.add(new TipItem("📞 জাতীয় জরুরি সেবা (National Emergency - 999)", "যেকোনো তাৎক্ষণিক পুলিশি সাহায্য, অ্যাম্বুলেন্স বা ফায়ার সার্ভিসের জন্য সরাসরি ৯৯৯ নম্বরে কল করুন। এটি সম্পূর্ণ ফ্রি।"));
        guideList.add(new TipItem("📞 নারী ও শিশু নির্যাতন প্রতিরোধ হেল্পলাইন (109)", "নারী ও শিশু নির্যাতন প্রতিরোধে ২৪ ঘণ্টা খোলা জাতীয় হেল্পলাইন ১০৯। যেকোনো হয়রানি বা নির্যাতনের ঘটনায় তাৎক্ষণিক তথ্য ও আইনি সহায়তা পাওয়া যায়।"));
        guideList.add(new TipItem("📞 সাইবার পুলিশ সেন্টার (Cyber Helpline)", "অনলাইনে ছবি বিকৃত করা, হুমকি বা সাইবার বুলিংয়ের শিকার হলে পুলিশের সাইবার হেল্পডেস্কে যোগাযোগ করুন। ফেসবুক পেজ: Cyber Police Centre, CID, Bangladesh Police।"));
        guideList.add(new TipItem("📞 জাতীয় আইনি সহায়তা হেল্পলাইন (16516)", "বিনামূল্যে আইনি পরামর্শ ও আইনি সহায়তার জন্য জাতীয় আইনগত সহায়তা প্রদান সংস্থার হটলাইন ১৬৫১৬ নম্বরে কল করুন।"));

        // Legal Rights in Bangladesh
        guideList.add(new TipItem("⚖️ নারী ও শিশু নির্যাতন দমন আইন (২০০০)", "ইভটিজিং, যৌন হয়রানি ও শারীরিক নির্যাতনের বিরুদ্ধে এই আইনে কঠোর শাস্তির বিধান রয়েছে। হয়রানির শিকার হলে থানায় সরাসরি এজাহার বা মামলা দায়েরের পূর্ণ আইনি অধিকার রয়েছে।"));
        guideList.add(new TipItem("⚖️ ডিজিটাল নিরাপত্তা ও সাইবার হয়রানি আইন", "অনলাইনে অনুমতি ছাড়া ছবি প্রকাশ, হুমকি, বা কুরুচিপূর্ণ মেসেজ পাঠানো শাস্তিযোগ্য অপরাধ। এসব তথ্যের স্ক্রিনশট ও প্রমাণ সংরক্ষণ করে আইনি পদক্ষেপ নেওয়া সম্ভব।"));
        guideList.add(new TipItem("⚖️ পারিবারিক সহিংসতা (প্রতিরোধ ও সুরক্ষা) আইন", "পারিবারিক যেকোনো শারীরিক বা মানসিক নির্যাতনের বিরুদ্ধে আদালত থেকে সুরক্ষা আদেশ (Protection Order) এবং চিকিৎসাগত বা আর্থিক ক্ষতিপূরণ পাওয়ার আইনি অধিকার রয়েছে।"));

        // Self-Defense Tips
        guideList.add(new TipItem("🛡️ আত্মরক্ষার কার্যকর কৌশল (Sensory Strikes)", "আক্রমণকারীর সংবেদনশীল অঙ্গ যেমন চোখ, থুতনি, নাক বা হাঁটুতে সজোড়ে আঘাত করে দ্রুত নিরাপদ স্থানে সরে যান এবং চিৎকার করে সাহায্য চান।"));
        guideList.add(new TipItem("🛡️ সচেতনতা ও সুরক্ষা সরঞ্জাম (Awareness & Tools)", "নিঝুম বা অন্ধকার রাস্তা এড়িয়ে চলুন। সাথে পেপার স্প্রে, হুইসেল বা চাবির রিং রাখুন এবং বিপদের সময় 'She' অ্যাপের SOS ফিচার বা Shake to SOS ব্যবহার করুন।"));

        SafetyGuideAdapter adapter = new SafetyGuideAdapter(guideList, inflater);
        listView.setAdapter(adapter);

        return view;
    }

    private static class SafetyGuideAdapter extends BaseAdapter {
        private final List<TipItem> list;
        private final LayoutInflater inflater;

        public SafetyGuideAdapter(List<TipItem> list, LayoutInflater inflater) {
            this.list = list;
            this.inflater = inflater;
        }

        @Override
        public int getCount() {
            return list.size();
        }

        @Override
        public Object getItem(int position) {
            return list.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View itemView = convertView;
            if (itemView == null) {
                itemView = inflater.inflate(R.layout.safety_tip_item, parent, false);
            }

            TextView tvTitle = itemView.findViewById(R.id.tvTipTitle);
            TextView tvDesc = itemView.findViewById(R.id.tvTipDesc);

            TipItem item = list.get(position);
            if (tvTitle != null) {
                tvTitle.setText(item.title);
            }
            if (tvDesc != null) {
                tvDesc.setText(item.description);
            }

            return itemView;
        }
    }
}
