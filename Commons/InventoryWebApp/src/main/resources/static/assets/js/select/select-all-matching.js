/*!
 * 区域/分类多选下拉增强：在 bootstrap-select 的搜索框内注入"全选匹配项"按钮。
 * 用法：给 <select class="selectpicker" data-select-all-matching="true" data-live-search="true"> 加属性即可。
 * 行为：打开下拉、输入关键字后，点击"✓ 全选匹配项"，把所有名称包含该关键字的选项与现有已选项合并选中。
 */
(function ($) {
  'use strict';

  function attachSelectAllMatching($select) {
    if ($select.data('samAttached')) return;
    $select.data('samAttached', true);

    function ensureButton() {
      var $wrap = $select.next('.bootstrap-select');
      if (!$wrap.length) return;
      var $bs = $wrap.find('.bs-searchbox');
      if (!$bs.length) return;
      if ($bs.find('.sam-btn').length) return;          // 仅注入一次
      var $input = $bs.find('input');

      var $btn = $('<button type="button" class="sam-btn btn btn-xs btn-link"' +
        ' style="width:100%;text-align:left;padding:4px 12px;font-weight:normal;' +
        'color:#337ab7;white-space:normal;margin:2px 0;">✓ 全选匹配项</button>');
      $bs.prepend($btn);

      $btn.on('click', function (e) {
        e.preventDefault();
        e.stopPropagation();                            // 防止 bootstrap-select 收起下拉
        var q = (($input.val() || '').trim().toLowerCase());
        var vals = [];
        $select.find('option').each(function () {
          var v = this.value;
          if (!v) return;                               // 跳过占位空选项
          var t = ($(this).text() || '').toLowerCase();
          if (q === '' || t.indexOf(q) !== -1) vals.push(v);
        });
        var cur = $select.val() || [];
        if (typeof cur === 'string') cur = [cur];
        var map = {};
        $.each(cur, function (i, v) { map[v] = true; });
        $.each(vals, function (i, v) { map[v] = true; });
        $select.selectpicker('val', Object.keys(map));
        $select.selectpicker('refresh');
        setTimeout(function () { $input.focus(); }, 0);  // 选完保持输入焦点，可继续筛选
      });
    }

    // 渲染/刷新/展开时都保证按钮存在（render 只重建选项 ul，搜索框持久，但保险起见每次确认）
    $select.on('rendered.bs.select refreshed.bs.select shown.bs.select', function () {
      ensureButton();
    });
    ensureButton();
  }

  $(function () {
    $('select[data-select-all-matching="true"]').each(function () {
      attachSelectAllMatching($(this));
    });
  });
})(jQuery);
